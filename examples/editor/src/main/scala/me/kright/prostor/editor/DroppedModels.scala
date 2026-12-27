package me.kright.prostor.editor

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scenefile.{Layout, LayoutModel, LayoutThing}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE

import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** Models let go over a scene: each becomes a thing under the mouse, several in a row to the right, each with its lowest point on what is there. How large they are is known when all are read:
 * until then one placeholder is seen, and no step is made. */
private[editor] final class DroppedModels(app: ProstorApp, scene: EditedScene, kinds: ModelKinds, sight: ThingSight, drop: ThingDrop, chosen: ChosenThings, camera: EditorCamera, tell: String => Unit) {
  private var awaited = ArraySeq.empty[(file: Path, model: LayoutModel, thing: LayoutThing)]
  /** what is told of the files that are not taken */
  private var refusals = ArraySeq.empty[String]
  /** with all that is awaited */
  private var next = scene.layout
  private var at = Pga3dPoint(0, 0, 0)
  /** seconds in which the system may still tell where the mouse is; 0 once it has */
  private var untilPlaced = 0.0

  /** some are not read yet */
  def isOpen: Boolean = awaited.nonEmpty

  def text: String = if (awaited.isEmpty) "" else s"${DroppedModels.named(awaited.map(one => FileNames.nameOf(one.file)))} will stand here once read; Esc gives it up"

  /** once a frame
   *
   * @param isFree nothing else is under way */
  def follow(isFree: Boolean): Unit = {
    val input = app.input
    if (input.dropped.nonEmpty) {
      if (isFree && !isOpen) take(new DroppedFiles(input.dropped, kinds)) else tell("not taken: end what is under way first, or give it up with Esc")
    }
    if (isOpen) {
      if (input.wasPressed(GLFW_KEY_ESCAPE)) {
        awaited = ArraySeq.empty
        scene.preview(scene.layout)
      } else {
        if (untilPlaced > 0) findPlace()
        // a number in the panel shows the scene without them
        if (!(scene.standing.layout eq next)) show()
        if (untilPlaced <= 0 && awaited.forall(one => isRead(one.model) || scene.standing.failure(one.model.name) != null)) put()
      }
    }
  }

  private def take(files: DroppedFiles): Unit = {
    var layout = scene.layout
    val far = ArraySeq.newBuilder[String]
    awaited = files.models.flatMap { file =>
      val model = FileNames.modelOf(layout, file)
      if (model == null) {
        far += FileNames.noWayTo(file)
        None
      } else {
        val thing = LayoutThing(layout.newName(model.name), model.name, at)
        layout = layout.withModel(model).withThing(thing)
        Some((file = file, model = model, thing = thing))
      }
    }
    refusals = far.result() ++ Option.when(files.refusal.nonEmpty)(files.refusal)
    if (awaited.isEmpty) tell(refusals.mkString("; ")) else untilPlaced = DroppedModels.secondsToPlace
  }

  /** On Wayland GLFW is silent about the mouse of a drag: it comes into the window after the drop. */
  private def findPlace(): Unit = {
    val input = app.input
    untilPlaced = if (input.isMouseInside) 0 else untilPlaced - app.dt
    at = sight.placeAt(camera.viewpoint, input.x, input.y, without = names.filter(scene.standing.layout.things.contains))
    show()
  }

  private def show(): Unit = {
    next = awaited.foldLeft(scene.layout)((layout, one) => layout.withModel(one.model).withThing(one.thing.copy(at = at)))
    scene.preview(next)
  }

  private def put(): Unit = {
    val (read, broken) = awaited.partition(one => isRead(one.model))
    refusals = broken.map(one => s"not added: ${scene.standing.failure(one.model.name).nn.getMessage}") ++ refusals
    var layout = scene.layout
    for ((one, place) <- read.zip(placesOf(read.map(_.thing.name)))) layout = layout.withModel(one.model).withThing(one.thing.moved(place))
    val before = names
    awaited = ArraySeq.empty
    if (read.isEmpty) {
      scene.preview(scene.layout)
      tell(refusals.mkString("; "))
    } else {
      val added = DroppedModels.named(read.map(_.thing.name))
      scene.put(layout, s"add $added")
      chosen.choose(before.filter(layout.things.contains))
      val far = read.map(_.model.file).filter(_.startsWith("../"))
      val lies = if (far.isEmpty) "" else s", ${DroppedModels.named(far)} stays where it lies: the scene finds it from its own folder"
      tell((s"$added added$lies" +: refusals).mkString("; "))
    }
  }

  /** along that axis of the world which goes to the right in the picture, for their boxes are along the axes */
  private def placesOf(names: ArraySeq[String]): ArraySeq[Placement] = {
    val right = camera.viewpoint.groups(0).cameras(0).axisRight
    val way = if (Math.abs(right.x) >= Math.abs(right.z)) Pga3dVector(Math.signum(right.x), 0, 0) else Pga3dVector(0, 0, Math.signum(right.z))
    var edge = 0.0
    names.zipWithIndex.map { (name, i) =>
      val box = sight.modelBoxOf(name).nn
      val (middle, half) = ((box.center - Pga3dPoint(0, 0, 0)).antiDotI(way), Math.abs(box.halfSize.antiDotI(way)))
      val along = if (i == 0) 0.0 else edge + half * DroppedModels.gap - (middle - half)
      edge = along + middle + half
      val (x, z) = (at.x + way.x * along, at.z + way.z * along)
      app.scene.move(scene.standing.node(name), Placement.at(x, at.y - box.min.y, z))
      val ground = if (i == 0) at.y else drop.heightBelow(name, without = this.names).getOrElse(at.y)
      Placement.at(x, ground - box.min.y, z)
    }
  }

  private def isRead(model: LayoutModel): Boolean = scene.standing.model(model.name) != null

  private def names: ArraySeq[String] = awaited.map(_.thing.name)
}


private object DroppedModels {
  private inline val secondsToPlace = 0.5
  /** between two of a row, in halves of the box of the second */
  private inline val gap = 0.2

  /** "car.glb", "3 things" */
  private def named(names: ArraySeq[String]): String = if (names.size == 1) names(0) else s"${names.size} things"
}
