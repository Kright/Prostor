package me.kright.prostor.editor

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.scenefile.{Layout, LayoutThing}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq

/** A new thing that goes with the mouse over whatever is there, its lowest point on it, or a lamp some metres above it: so it is seen at once where it shines. A click or Enter puts it, Esc or the right button takes it away. */
private[editor] final class HangingThing(app: ProstorApp, scene: EditedScene, sight: ThingSight, chosen: ChosenThings) {
  private var name: String | Null = null
  /** with the thing, wherever it is */
  private var next = scene.layout
  private var place = Placement.id

  def isOpen: Boolean = name != null

  /** null for nothing */
  def hanging: String | Null = name

  def text: String = if (name == null) "" else s"$name: a click puts it, with Ctrl on whole metres${if (next.thing(name.nn).shape == null) "" else ", by its sides"}; Esc takes it away"

  /** @param layout with its model */
  def begin(layout: Layout, thing: LayoutThing, viewpoint: Viewpoint): Unit = {
    name = thing.name
    next = layout.withThing(thing)
    scene.preview(next)
    follow(viewpoint, isPut = false)
  }

  /** once a frame while it [[isOpen]] */
  def follow(viewpoint: Viewpoint): Unit = {
    val input = app.input
    if (input.wasPressed(GLFW_KEY_ESCAPE) || input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_RIGHT)) {
      name = null
      scene.preview(scene.layout)
    } else follow(viewpoint, isPut = input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT) || input.wasPressed(GLFW_KEY_ENTER) || input.wasPressed(GLFW_KEY_KP_ENTER))
  }

  private def follow(viewpoint: Viewpoint, isPut: Boolean): Unit = {
    val hanging = name.nn
    val seen = sight.placeAt(viewpoint, app.input.x, app.input.y, without = ArraySeq(hanging))
    val thing = next.thing(hanging)
    val shape = thing.shape
    val at = if (!app.input.isCtrlDown) seen
      else if (shape == null) Pga3dPoint(Math.rint(seen.x), seen.y, Math.rint(seen.z))
      else Pga3dPoint(HangingThing.onMetres(seen.x, shape.size.x), seen.y, HangingThing.onMetres(seen.z, shape.size.z))
    val height = if (thing.lamp != null) LampMarks.edge else -sight.lowestOf(hanging)
    place = Placement.at(at.x, at.y + height, at.z, thing.yaw, pitch = thing.pitch, bank = thing.bank)
    app.scene.move(scene.standing.node(hanging), place)
    if (isPut) {
      name = null
      scene.put(next.moved(hanging, place), s"add $hanging")
      chosen.choose(ArraySeq(hanging))
    }
  }
}


private[editor] object HangingThing {
  /** the nearest middle of what is so long, that has the lesser side on whole metres: boxes of 1 and of 2 m side by side meet without a gap */
  def onMetres(middle: Double, length: Double): Double = Math.rint(middle - length / 2) + length / 2
}
