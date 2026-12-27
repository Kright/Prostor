package me.kright.prostor.scene.question

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{Camera, ViewGroup}
import me.kright.prostor.model.{Material, MaterialState}
import me.kright.prostor.scene.{CasterState, MaterialCoverage, NodeStanding, NodeVersion, PartExplanation, SceneExplanation, SceneMaterial, SceneNode, ScenePart, ScreenPixel, VersionChoice, VersionExplanation, ViewExplanation, ViewKind, ViewVerdict, given}
import me.kright.prostor.scene.cull.SceneCuller
import me.kright.prostor.scene.gpu.{LodRange, ObjectTable, PlacedPart}
import me.kright.prostor.scene.pipeline.SceneDrawer
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.immutable.ArraySeq

/** Finds in what a [[SceneQuestion]] has seen what has become of a node, and in the tables of the scene why. Made in the list of the question.
 *
 * @param stand of the root of `node` */
private[scene] final class SceneExplainer(question: SceneQuestion, node: SceneNode, stand: Int, objects: ObjectTable, culler: SceneCuller, drawer: SceneDrawer,
                                          hasLighting: Boolean)(using VulkanDevice) extends AutoCloseable {
  import question.viewpoint

  /** the largest first */
  private val parts = node.placedAt(stand).sortBy(part => -pixelsOf(nearestOf(part)))
  private val tested = parts.filter(!_.isHidden).take(SceneExplainer.mostTested)
  private val test = if (tested.isEmpty) null else new DepthTest(question, tested, culler, drawer)

  def await(): SceneExplanation = {
    question.await()
    SceneExplanation(node, NodeStanding.InScene, node.inWorld(stand), node.box(stand), question.views.map(_.name), parts.map(explained))
  }

  override def close(): Unit = question.close()

  private def slotsOf(part: PlacedPart): Range = part.firstSlot until part.firstSlot + part.count

  private def distanceTo(slot: Int): Double = (objects.sphere(slot).center - viewpoint.position).norm

  private def nearestOf(part: PlacedPart): Int = slotsOf(part).minBy(distanceTo)

  /** metres that a pixel covers at the nearest point of the ball, 0 within it */
  private def pixelAt(slot: Int): Double =
    Math.max((objects.sphere(slot).center - viewpoint.sizesFrom).norm - objects.sphere(slot).r, 0) * viewpoint.sizeAngle

  private def pixelsOf(slot: Int): Double = {
    val (distance, radius) = ((objects.sphere(slot).center - viewpoint.sizesFrom).norm, objects.sphere(slot).r)
    if (distance <= radius) Double.PositiveInfinity else 2 * radius / (distance * viewpoint.sizeAngle)
  }

  private def explained(placed: PlacedPart): PartExplanation = {
    val part = placed.part
    val nearest = nearestOf(placed)
    PartExplanation(part.node, part.mesh.mesh.name, part.material.value.name, objects.buckets(part.bucket), placed.count, distanceTo(nearest), pixelsOf(nearest),
      hiddenBy = part.node.nearestAbove(!_.isShown),
      version = if (placed.isHidden || question.shownAt(nearest).isNothing) null else versionOf(placed, nearest),
      views = if (placed.isHidden) ArraySeq.empty else question.views.indices.to(ArraySeq).map(inView(placed, _)),
      casterOf(part, nearest),
      notesOf(part.material))
  }

  private def versionOf(placed: PlacedPart, slot: Int): VersionExplanation = {
    val mesh = placed.part.mesh
    val shown = question.shownAt(slot)
    val version = Math.max(mesh.lodOf(shown.version), placed.streams.mesh.firstLod)
    val scale = if (mesh.mesh.sphere.r == 0) 0.0 else objects.sphere(slot).r / mesh.mesh.sphere.r
    val pixel = pixelAt(slot)

    def pixelsOff(version: Int): Double = if (placed.streams.lod(version).error == 0) 0 else placed.streams.lod(version).error * scale / pixel

    val fixing = placed.part.node.nearestAbove(_.fixedVersion >= 0)
    val tuning = placed.part.node.nearestAbove(_.lod != null)
    VersionExplanation(version, mesh.lodCount, placed.streams.lod(version).indexCount / 3, placed.streams.lod(version).error * scale, pixelsOff(version),
      nextPixels = if (version + 1 < mesh.lodCount) pixelsOff(version + 1) else null,
      eighths = shown.eighths, isEnding = shown.isEnding, isBeginning = shown.isBeginning,
      choice = if (fixing != null) VersionChoice.Fixed(fixing)
        else if (objects.buckets(placed.bucket).coverage == MaterialCoverage.Marking) VersionChoice.Marking
        else if (tuning != null && tuning.lod.nn.distances.nonEmpty && !tuning.lod.nn.childrenAreVersions) VersionChoice.Distances(tuning)
        else if (tuning != null && tuning.lod.nn.detail != 1) VersionChoice.Detail(tuning)
        else VersionChoice.Rule,
      ofNodes = nodeVersionOf(placed.part.node))
  }

  private def nodeVersionOf(node: SceneNode): NodeVersion | Null = {
    val versions = node.versionsAbove
    if (versions == null || (versions eq node)) null else NodeVersion(node.versionBelow(versions), versions.children.size, versions)
  }

  private def inView(placed: PlacedPart, number: Int): ViewExplanation = {
    val view = question.views(number)
    val seen = slotsOf(placed).filter(view.isSeen)
    if (!placed.isFor(view.kind)) {
      val by = placed.part.node.nearestAbove(node => (node.seenIn & view.kind.bit) == 0)
      ViewExplanation(view.name, view.kind, ViewVerdict.NotForKind(by.nn), objects = 0, pixel = null)
    } else if (slotsOf(placed).forall(question.shownAt(_).isNothing)) {
      val range = LodRange.of(placed.part.node)
      val isEarly = question.shownAt(nearestOf(placed)).isBeginning
      ViewExplanation(view.name, view.kind, if (isEarly) ViewVerdict.NotBegun(range.beginsBy.nn, range.begin) else ViewVerdict.Ended(range.endsBy.nn, range.end), objects = 0, pixel = null)
    } else if (seen.isEmpty) {
      val nearest = slotsOf(placed).map(question.ballOf(placed, _)).minBy(view.sides.metresTo)
      val verdict = ViewVerdict.Beyond(view.sides.sideOf(nearest), Math.max(view.sides.metresTo(nearest), 0))
      ViewExplanation(view.name, view.kind, verdict, objects = 0, pixel = null)
    } else {
      val screen = view.screen
      ViewExplanation(view.name, view.kind, verdictOf(placed, view, number, seen), seen.size,
        pixel = if (screen == null) null else SceneExplainer.pixelOf(screen, objects.sphere(seen.minBy(distanceTo)).center))
    }
  }

  private def verdictOf(placed: PlacedPart, view: AskedView, number: Int, seen: IndexedSeq[Int]): ViewVerdict = {
    val screen = view.sidesOfScreen
    val inTest = tested.indexWhere(_.firstSlot == placed.firstSlot)
    if (view.kind == ViewKind.Mirror) ViewVerdict.Drawn
    else if (screen == null || seen.forall(slot => screen.metresTo(question.ballOf(placed, slot)) > 0)) ViewVerdict.OffScreen
    else if (inTest < 0) ViewVerdict.Drawn
    else test.nn.verdictOf(inTest, number)
  }

  private def casterOf(part: ScenePart, slot: Int): CasterState = {
    val hiding = part.node.nearestAbove(node => (node.seenIn & ViewKind.Shadow.bit) == 0)
    MaterialCoverage.of(part.material.value) match {
      case _ if !hasLighting => CasterState.NoLighting
      case _ if part.lens >= 0 => CasterState.Lens
      case MaterialCoverage.Blended => CasterState.Blended
      case MaterialCoverage.Marking => CasterState.Marking
      case _ if hiding != null => CasterState.NotForShadows(hiding)
      case _ => if (objects.casters.isMoving(slot)) CasterState.Moving else CasterState.Still
    }
  }

  private def notesOf(material: SceneMaterial): ArraySeq[String] = {
    ArraySeq.from(Option(material.note)) ++ (material.value.state match {
      case MaterialState.Opaque => None
      case MaterialState.CutOut(least) if material.value.opacity < least => Some(s"$material has an opacity of ${material.value.opacity}, under its cut of $least: all of it is a hole")
      case _ if material.value.opacity == 0 && material.value.transmission == 0 => Some(s"$material has an opacity of 0")
      case _ => None
    })
  }
}


private[scene] object SceneExplainer {
  /** each is drawn alone into a cleared depth, by every display */
  inline val mostTested = 256

  /** null if it is on no pixel of `screen` */
  def pixelOf(screen: ViewGroup, place: Pga3dPoint): ScreenPixel | Null = {
    val camera: Camera = screen.cameras(0)
    val window = camera.window
    val toPlace = place - camera.eye
    val ahead = toPlace.antiDotI(camera.axisForward)
    val x = Math.floor((toPlace.antiDotI(camera.axisRight) / ahead - window.left) / window.width * screen.width)
    val y = Math.floor((window.top - toPlace.antiDotI(camera.axisUp) / ahead) / window.height * screen.height)
    if (ahead > 0 && x >= 0 && x < screen.width && y >= 0 && y < screen.height) ScreenPixel(screen.x + x.toInt, screen.y + y.toInt) else null
  }
}
