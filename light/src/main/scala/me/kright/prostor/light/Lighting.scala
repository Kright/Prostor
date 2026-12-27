package me.kright.prostor.light

import me.kright.gametools.flatarray.{FlatArray, FlatBuffer}
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.light.lamp.{KeptRows, LampGrids, SoughtNode}
import me.kright.prostor.light.shadow.PreciseBox
import me.kright.prostor.model.{Placement, SeenArea}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuAddress

import java.util.concurrent.Executor
import java.util.{Arrays, Objects}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** The lamps of a scene made with [[LampLighting]]: they go with its nodes, glow by their lenses, light things, and far away are points. On the
 * thread that changes the scene; closed before it.
 *
 * @param tell     takes what a program should know, a line each: a lamp left out for want of its node, shadows there is no memory for
 * @param executor fills the grid of lamps that stand, so where thousands come and go the loop does not wait; by default the loop does it. A lamp shines in the
 *                 frame in which it is lit or comes, but for those of a node at over [[LampGrids.mostEarly]] places, and for the rest where more than that
 *                 come together: they do when the grid is there */
final class Lighting(compiler: ShaderCompiler, val scene: Scene, private[light] val tell: String => Unit = System.err.println(_), executor: Executor = _.run())
                    (using VulkanDevice) extends LampCandela, AutoCloseable {
  private val scope = new CloseableScope
  private val beams = scope(new BeamPictures)
  @volatile private var ofPoints: FarLamps | Null = null
  @volatile private var ofShadows: ShadowCuller | Null = null
  /** there once [[ofShadows]] is */
  private var ofRows: MapRowPlacer | Null = null
  private var countsMaps = false
  /** what shaders have of all this, by the last [[draw]] */
  private[light] val frame: FrameLamps = new FrameLamps
  private val grids = scope(new LampGrids(frame, executor))
  private[light] val rows = scope(new KeptRows[LampRow]("lamps/rows"))

  private val lamps = ArrayBuffer[PlacedLamp]()
  private[light] val boxes: ArrayBuffer[PlacedBox] = ArrayBuffer[PlacedBox]()

  /** whose the numbers are; what follows is by them too */
  private val owners = ArrayBuffer[PlacedLamp]()
  private val places = FlatBuffer[Placement]()
  /** where one of them is now */
  private val found = FlatArray[Placement](1)
  /** groups that cast no shadow in their light, -1 for none */
  private[light] var excepts = new Array[Int](0)
  private var nextInLens = new Array[Int](0)
  private var areLensesShared = false

  /** A lamp that goes with a node. It is out while the node is hidden, and gone when that is removed.
   *
   * The meshes of that very node that emit are its lens: they glow as much as the lamp shines towards the eye and cast no shadow in the light of any
   * lamp. Lamps at one node share it.
   *
   * @param node          a node at many places has a lamp at each
   * @param name          of a node below it, or the end of its path, as in [[SceneNode.node]]: it is waited for while the model is read
   * @param shinesThrough casts no shadow in this light, with all below it: the car whose headlamp it is. If it stands at as many places as the lamp, each
   *                      lamp shines through its own
   * @param lens          the material of the lens, when others of the node emit too */
  def add(lamp: Lamp, node: SceneNode, name: String | Null = null, shinesThrough: SceneNode | Null = null, lens: String | Null = null): PlacedLamp = {
    if (!node.isInScene) throw new IllegalArgumentException(s"a lamp is to go with $node, which is in no scene")
    add(new PlacedLamp(new SoughtNode(node, name), lamp, Placement.id, shinesThrough, lens))
  }

  /** a lamp without a node and without a source to see */
  def add(lamp: Lamp, place: Placement): PlacedLamp = add(new PlacedLamp(null, lamp, place, shinesThrough = null, lens = null))

  /** Shadows in this box are fine enough to be seen from within it: a cabin around its driver. See [[PreciseBoxes]]. */
  def addPreciseBox(node: SceneNode, box: Pga3dAABB, priority: Int = 0): PlacedBox = {
    if (!node.isInScene) throw new IllegalArgumentException(s"a precise box is to go with $node, which is in no scene")
    PreciseBox.requireSize(box)

    val placed = new PlacedBox(node, box, priority)
    boxes += placed
    placed
  }

  /** no lamp has this number or a greater one */
  def count: Int = owners.length

  /** by the numbers of [[LampMaps]] and [[LampGrid]] */
  def nameOf(number: Int): String = {
    val lamp = owners(number)
    if (lamp.count == 1) lamp.toString else s"$lamp, place ${number - lamp.first}"
  }

  /** 0 for one that a grid has yet and that is gone */
  override def candela(number: Int, toX: Double, toY: Double, toZ: Double): Double = if (number >= owners.length) 0 else {
    val lamp = owners(number)
    val pose = places(number).pose
    val (right, up, ahead) = (pose.axisX, pose.axisY, pose.axisZ)
    lamp.factorOf(number - lamp.first) * lamp.lamp.beam.towards(
      right.x * toX + right.y * toY + right.z * toZ, up.x * toX + up.y * toY + up.z * toZ, ahead.x * toX + ahead.y * toY + ahead.z * toZ)
  }

  /** What the lamps at a node and below it give, the strongest first, for `app.explain`.
   *
   * @param stand of its root */
  def notesOf(node: SceneNode, stand: Int = 0): ArraySeq[String] = {
    val here = ArraySeq.from(lamps.filter(lamp => !lamp.isClosed && lamp.at != null && lamp.at.nn.isWithin(node))).sortBy(lamp => -Lighting.candelaOf(lamp, stand))
    here.take(Lighting.mostNotes).map(Lighting.noteOf(_, stand)) ++ Option.when(here.size > Lighting.mostNotes)(s"and ${here.size - Lighting.mostNotes} weaker lamps")
  }

  private[light] def mapScale(number: Int): Double = {
    val lamp = owners(number)
    if (lamp.castsShadow) lamp.mapScale else 0
  }

  /** Once a frame, before [[Scene.select]]: finds the nodes that have come, moved and gone. */
  def update(): Unit = {
    grids.begin()
    var i = 0
    while (i < lamps.length) {
      val lamp = lamps(i)
      val node = lamp.at
      if (lamp.isThere && node != null && !node.isInScene) release(lamp)
      val isKept = !lamp.isClosed && (lamp.sought == null || lamp.sought.root.isInScene) && (lamp.isThere || isSettled(lamp))
      if (isKept) {
        if (lamp.isThere) {
          follow(lamp)
          if (lamp.shinesThrough != null) findExcepts(lamp)
        }
        i += 1
      }
      else {
        lamps.remove(i)
        release(lamp)
        lamp.close()
      }
    }
    FastRange.cfor(boxes.length - 1, _ >= 0, _ - 1) { i =>
      if (!boxes(i).node.isInScene) boxes(i).close()
      if (boxes(i).isClosed) boxes.remove(i)
    }
  }

  /** After [[Scene.select]]: draws the shadows of one viewpoint and writes the light of `list`, for [[Scene.opaque]], [[Scene.blended]], mirrors and
   * [[drawFar]]. */
  def draw(list: VulkanCommandList, seen: SceneSelection, maps: LightMaps): FrameLight = {
    grids.update(seen.viewpoint.origin)
    maps.draw(list, seen, frame)
    frame.take(list, seen.viewpoint.origin, sendRows(list), rowCount, maps.settings.lampPixels, maps.sun, maps.lamps, if (areLensesShared) nextInLens else null)
    frame
  }

  /** What the last [[draw]] has given: in the same list a `Viewpoint.withOriginOf` that of `draw` has the same light and shadows, coarser where it is farther from there. */
  def drawn: FrameLight = frame

  /** a grid may have lamps that are gone by now */
  private[light] def rowCount: Int = Math.max(owners.length, frame.still.end)

  private[light] def sendRows(list: VulkanCommandList): GpuAddress[LampRow] = rows.send(list, rowCount)(i => rowOf(i))

  /** whether [[counts]] are kept, which reads them back from the GPU: [[ShadowCuller.isCounting]] */
  def isCounting: Boolean = countsMaps

  def isCounting_=(isCounting: Boolean): Unit = {
    countsMaps = isCounting
    if (ofShadows != null) ofShadows.nn.isCounting = isCounting
  }

  /** maps of shadows that the last list has drawn that had any to draw and is done by now */
  def counts: ArraySeq[ShadowMapCounts] = if (ofShadows == null) ArraySeq.empty else ofShadows.nn.counts

  /** The points of far lamps, by the last [[draw]]: after all that is opaque, before what is blended. */
  def drawFar(list: VulkanCommandList, draws: SceneDraws): Unit = {
    if (frame.count > 0) points.draw(list, draws, frame)
  }

  override def close(): Unit = scope.close()

  private def findExcepts(lamp: PlacedLamp): Unit = {
    val body = lamp.shinesThrough.nn
    for (stand <- FastRange(lamp.count)) {
      excepts(lamp.first + stand) = if (body.isInScene) scene.groupOf(body, if (body.standCount == 1) 0 else stand) else -1
    }
  }

  /** Compiles the shaders of shadows and of far lamps, on any thread. Without it the first frame that has a lamp or the sun does it and is late. */
  def prepare(): Unit = {
    culler
    points
  }

  /** for all maps; made for the first, with the pipelines of the scene for them */
  private[light] def culler: ShadowCuller = {
    val made = ofShadows
    if (made != null) made else synchronized {
      if (ofShadows == null) {
        scene.prepare(ShadowImage.formats)
        ofRows = scope(new MapRowPlacer(compiler))
        val culler = scope(new ShadowCuller(compiler))
        culler.isCounting = countsMaps
        ofShadows = culler
      }
      ofShadows.nn
    }
  }

  /** for the maps of lamps around all viewpoints */
  private[light] def placer: MapRowPlacer = {
    culler
    ofRows.nn
  }

  private def points: FarLamps = {
    val made = ofPoints
    if (made != null) made else synchronized {
      if (ofPoints == null) ofPoints = scope(new FarLamps(compiler, scene.environment))
      ofPoints.nn
    }
  }

  private inline def rowOf(i: Int): LampRow = {
    val owner = if (i < owners.length) owners(i) else Lighting.nobody
    LampRow.of(owner.lamp, beams(owner.lamp.beam), places(i), owner.glowing, factor = owner.factorOf(i - owner.first))
  }

  private def add(lamp: PlacedLamp): PlacedLamp = {
    lamps += lamp
    try settle(lamp) catch {
      case e: Throwable =>
        lamps -= lamp
        release(lamp)
        throw e
    }
    lamp
  }

  private def follow(lamp: PlacedLamp): Unit = {
    val node = lamp.at
    val moves = if (node == null) 0 else node.moves
    val isSeen = node == null || node.isSeen
    val isTouched = lamp.isChanged || lamp.moves != moves || lamp.isSeen != isSeen
    if (isTouched) lamp.restlessTill = grids.now + LampGrids.framesToRest
    if (grids.now <= lamp.restlessTill) {
      val isOfFew = lamp.count <= LampGrids.mostEarly
      val isElsewhere = isOfFew && hasLeft(lamp, isTouched)
      if (isElsewhere) {
        // by these numbers it is in the grid, where it was; by others it is among those that move
        release(lamp)
        settle(lamp)
      }
      val isNew = lamp.moves < 0
      lamp.moves = moves
      lamp.isSeen = isSeen
      lamp.isChanged = false
      for (stand <- FastRange(lamp.count)) {
        val number = lamp.first + stand
        writePlace(lamp, stand)
        if (isTouched) rows.change(number)
        if (!found(0).isSame(places(number))) {
          rows.change(number)
          places(number) = found(0)
          if (!isNew || isElsewhere) grids.move(number)
        }
        if (lamp.factorOf(stand) > 0) grids.light(number)
        grids.put(number, LampVolume.of(lamp.lamp, places(number).pose), isOfFew)
      }
    }
  }

  /** it shines where the grid of those that stand does not have it */
  private def hasLeft(lamp: PlacedLamp, isTouched: Boolean): Boolean = {
    var stand = 0
    while (stand < lamp.count) {
      val number = lamp.first + stand
      if ((isTouched || grids.isMoving(number)) && grids.isStanding(number)) {
        writePlace(lamp, stand)
        if (grids.isElsewhere(number, LampVolume.of(lamp.lamp, found(0).pose))) return true
      }
      stand += 1
    }
    false
  }

  private def writePlace(lamp: PlacedLamp, stand: Int): Unit = {
    val node = lamp.at
    if (node == null) found(0) = lamp.place else node.writeInWorld(found, 0, stand)
  }

  private def isSettled(lamp: PlacedLamp): Boolean = {
    try {
      settle(lamp)
      true
    } catch {
      case e: (NoSuchElementException | IllegalArgumentException) =>
        tell(s"a lamp is left out: ${e.getMessage}")
        false
    }
  }

  /** gives it numbers and a lens, if its node is there */
  private def settle(lamp: PlacedLamp): Unit = {
    val node = if (lamp.sought == null) null else lamp.sought.find()
    if (lamp.sought == null || node != null) {
      lamp.count = if (node == null) 1 else node.standCount
      lamp.first = freeNumbers(lamp.count)
      lamp.at = node
      lamp.moves = -1
      FastRange.cfor(lamp.first, _ < lamp.first + lamp.count, _ + 1) { number =>
        owners(number) = lamp
        excepts(number) = -1
        rows.change(number)
      }
      if (node != null) bindLenses(node)
    }
  }

  private def release(lamp: PlacedLamp): Unit = if (lamp.isThere) {
    FastRange.cfor(lamp.first, _ < lamp.first + lamp.count, _ + 1) { number =>
      owners(number) = Lighting.nobody
      nextInLens(number) = -1
      excepts(number) = -1
      rows.change(number)
      grids.remove(number)
    }
    while (owners.nonEmpty && (owners.last eq Lighting.nobody)) owners.dropRightInPlace(1)
    val node = lamp.at
    lamp.first = -1
    lamp.at = null
    if (node != null && node.isInScene) bindLenses(node)
  }

  /** @return the first of so many in a row; those that a grid still has are not free */
  private def freeNumbers(count: Int): Int = {
    var first = 0
    var end = 0
    val most = Math.max(owners.length, grids.end)
    while (end < most && end - first < count) {
      if (end < owners.length && (owners(end) ne Lighting.nobody) || grids.isStanding(end)) first = end + 1
      end += 1
    }
    while (owners.length < first + count) owners += Lighting.nobody
    while (places.size < owners.length) places += Placement.id
    grids.reserve(owners.length)
    if (nextInLens.length < owners.length) {
      excepts = Arrays.copyOf(excepts, 2 * owners.length)
      val before = nextInLens.length
      nextInLens = Arrays.copyOf(nextInLens, 2 * owners.length)
      Arrays.fill(nextInLens, before, nextInLens.length, -1)
    }
    first
  }

  /** the lens of a node is that of its first lamp, the others are found by `nextInLens` */
  private def bindLenses(node: SceneNode): Unit = {
    val ofNode = lamps.filter(_.at eq node)
    val glows = node.parts.exists(_.glows)
    if (glows) scene.lens(node, lamp = null)
    // one that names no material comes first: those that do have theirs after it
    for (name <- ofNode.map(_.lens).distinct.sortBy(_ != null)) {
      val sharing = ofNode.filter(lamp => Objects.equals(lamp.lens, name))
      val area = if (glows || name != null) scene.lens(node, sharing.head.first, if (name == null) null else materialOf(node, name)) else SeenArea.none
      for ((lamp, i) <- sharing.zipWithIndex) {
        lamp.glowing = area
        for (stand <- FastRange(lamp.count)) {
          rows.change(lamp.first + stand)
          nextInLens(lamp.first + stand) = if (i + 1 < sharing.length) sharing(i + 1).first + stand else -1
        }
      }
    }
    areLensesShared = owners.indices.exists(nextInLens(_) >= 0)
  }

  private def materialOf(node: SceneNode, name: String): SceneMaterial = {
    val materials = node.parts.map(_.material)
    materials.find(_.value.name == name).getOrElse(
      throw new NoSuchElementException(s"no material of $node is called '$name', there are ${materials.map(_.value.name).distinct.mkString(", ")}"))
  }
}


private object Lighting {
  /** has the numbers between those of lamps */
  private val nobody = new PlacedLamp(null, Lamp(Beam.point(1), LampColor.white, reach = 0), Placement.id, shinesThrough = null, lens = null)
  private inline val mostNotes = 4
  /** metres to what a lamp over a yard or in a room lights */
  private inline val noted = 3.0

  /** as it is now, along its axis */
  private def candelaOf(lamp: PlacedLamp, stand: Int): Double = lamp.dimmed(stand) * lamp.lamp.beam.candela

  private def noteOf(lamp: PlacedLamp, stand: Int): String = {
    val (candela, reach, beam) = (candelaOf(lamp, stand), lamp.lamp.reach, lamp.lamp.beam)
    val lux = lamp.dimmed(stand) * lamp.lamp.luxAt(noted)
    val light = if (candela == 0) "is out" else s"gives ${CountText.number(candela)} cd: ${CountText.number(lux)} lx on what is ${CountText.metres(noted)} away, none from ${CountText.metres(reach)} on${
      if (beam.picture == null && beam.outer < Math.PI) s", along its +z and to ${CountText.number(beam.outer)} radians from there" else ""}"
    s"the lamp at ${lamp.at} $light"
  }
}
