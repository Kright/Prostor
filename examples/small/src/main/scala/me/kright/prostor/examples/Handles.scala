package me.kright.prostor.examples

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.{OrbitCamera, OrbitView}
import me.kright.prostor.engine.handle.PlaceHandles
import me.kright.prostor.model.*
import me.kright.prostor.scene.SceneNode
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

/** Three boxes to be moved, turned and scaled, one or several at once, by the mouse or by the keys of Blender, and a step back for each time. A click chooses a box, with Shift one more. */
@main def handles(options: String*): Unit = {
  Using.resource(new ProstorApp("Handles", 1280, 720, HeadlessRun.of(options)))(playHandles)
}

def playHandles(app: ProstorApp): Unit = {
  val stone = Material("stone", baseColor = LinearColor(0.35, 0.33, 0.3), roughness = 0.8)
  app.build("floor")(Model(SolidMesh.box("floor", -10, -0.2, -10, 10, 0, 10), stone))
  def box(name: String, x: Double, color: LinearColor): SceneNode =
    app.build(name, Placement.at(x, 0, 0, yaw = 0.3 * x))(Model(SolidMesh.box(name, -0.5, 0, -0.5, 0.5, 1, 0.5), Material(name, baseColor = color, roughness = 0.5))).root
  val boxes = ArraySeq(box("box", 0, LinearColor(0.8, 0.2, 0.04)), box("left box", 2.5, LinearColor(0.1, 0.3, 0.6)), box("right box", -2.5, LinearColor(0.7, 0.6, 0.2)))
  var chosen = ArraySeq(boxes(0))

  def boxOf(nodes: ArraySeq[SceneNode]) = nodes.flatMap(node => Option(node.box())).reduceOption(_.union(_)).orNull

  val camera = new OrbitCamera(OrbitView.looking(from = Pga3dPoint(2, 3, -6), to = Pga3dPoint(0, 0.5, 0)))
  camera.all = () => boxOf(boxes)
  camera.chosen = () => boxOf(chosen)
  val handles = new PlaceHandles
  handles.byKeys = true
  var starts = ArraySeq.empty[(node: SceneNode, place: Placement)]
  val undo = mutable.Stack[ArraySeq[(node: SceneNode, place: Placement)]]()

  while (app.nextFrame()) {
    val input = app.input
    camera.follow(input, app.dt, app.height)
    val viewpoint = app.look(camera)

    if (!handles.isHeld) {
      if (input.wasPressed(GLFW_KEY_COMMA)) handles.ofThing = !handles.ofThing
      if (input.wasPressed(GLFW_KEY_Z) && input.isCtrlDown && undo.nonEmpty) undo.pop().foreach(last => app.scene.move(last.node, last.place))
      starts = chosen.map(node => (node = node, place = node.places(0)))
    }
    if (chosen.nonEmpty) {
      val middle = PlaceHandles.middle(FlatArray.from(starts.map(_.place)))
      if (handles.follow(middle, viewpoint, input)) starts.foreach(start => app.scene.move(start.node, handles.carried(start.place)))
      if (handles.isDone) undo.push(starts)
      handles.draw(app.lines, viewpoint)
    }
    if (input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT) && (chosen.isEmpty || handles.handle == null)) {
      val hit = app.pick(input.x, input.y).map(_.node.root).find(boxes.contains)
      chosen = if (!input.isShiftDown) ArraySeq.from(hit) else chosen.filterNot(hit.contains) ++ hit.filterNot(chosen.contains)
    }

    app.text.line("click, Shift+click  choose    G R S  then X Y Z, a number    Ctrl  by steps    ,  axes of the box or of the world    Ctrl+Z  undo    middle button, numpad  the camera", y = 0.03, size = 0.02)
    app.text.line(if (handles.isHeld) handles.text else chosen.mkString(", "), y = 0.08)
    app.draw(viewpoint)
  }
}
