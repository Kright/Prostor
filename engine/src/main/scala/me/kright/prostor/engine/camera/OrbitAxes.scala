package me.kright.prostor.engine.camera

import me.kright.prostor.engine.{ButtonTaken, FrameInput, ProstorApp, given}
import me.kright.prostor.view.DisplayArea

import imgui.ImGui
import imgui.flag.ImGuiCond
import org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT

/** The axes of the world in the top right corner of a picture, as Blender has them. A click on a ball goes to the view from there, and from there to the opposite one; a drag goes round; the buttons under it, dragged,
 * come nearer and go aside, for who has no middle button, and the last one, clicked, takes the perspective away. At the top left is the name of the view. All stands under a main menu bar of ImGui, if there is one.
 *
 * It is drawn by ImGui, for tools: the app needs `panels = true`. */
final class OrbitAxes(app: ProstorApp, camera: OrbitCamera) {
  /** pixels of the window at its right that a panel has: the axes stand left of it */
  var right = 0.0

  private val left = new ButtonTaken(GLFW_MOUSE_BUTTON_LEFT)
  private val shape = new OrbitAxesShape
  private var grip: OrbitGrip | Null = null
  private var isDragged = false
  private var fromX, fromY, lastX, lastY = 0.0

  /** what is held, or what a click would take; null beside them */
  def under: OrbitGrip | Null = grip

  def isHeld: Boolean = left.isDown

  /** the middle of a part, as `input.x` and `input.y`, by the last [[follow]] or [[draw]] */
  def placeOf(grip: OrbitGrip): (x: Double, y: Double) = {
    val place = shape.placeOf(grip)
    (x = place.x / app.windowShare, y = place.y / app.windowShare)
  }

  /** "Top Orthographic", "User Perspective" */
  def name: String = s"${Option(OrbitSide.of(camera.view)).fold("User")(_.toString)} ${if (isFlat) "Orthographic" else "Perspective"}"

  private def isFlat: Boolean = camera.isOrthographic && !camera.isFlying

  /** Once a turn, after `camera.follow` and before the program answers a click: one that is for the axes is not in the input any more. Not while something else has the mouse. */
  def follow(): Unit = {
    app.requirePanels("OrbitAxes")
    val input = app.input
    val wasHeld = left.isDown
    left.read(input)
    val area = place()
    val (x, y) = (input.x * app.windowShare, input.y * app.windowShare)
    if (left.isDown) drag(input, x, y, area.height)
    else {
      val clicked = grip
      if (wasHeld && !isDragged && clicked != null) {
        if (clicked == OrbitGrip.Perspective) camera.isOrthographic = !camera.isOrthographic
        else if (clicked.side != null) go(clicked.side)
      }
      val isFree = input.isMouseInside && !input.capturesMouse && !camera.isFlying && !ImGui.getIO.getWantCaptureMouse
      grip = if (isFree) shape.at(x, y) else null
      if (grip != null && input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT)) {
        left.take(input)
        isDragged = false
        fromX = x
        fromY = y
      }
    }
    lastX = x
    lastY = y
  }

  /** Between `nextFrame` and `draw`, under all panels.
   *
   * @param chosen a line under the name of the view */
  def draw(chosen: String = ""): Unit = {
    val area = place()
    val list = ImGui.getBackgroundDrawList
    OrbitAxesPaint.drawAxes(list, shape, grip, isFlat)
    OrbitAxesPaint.drawText(list, area.x + 0.8 * shape.letter, topOf(area) + 0.8 * shape.letter, name, chosen)
    val hinted = grip
    if (hinted != null && !left.isDown) {
      // to the left: at the right are its neighbours and a panel
      ImGui.setNextWindowPos((lastX - shape.letter).toFloat, (lastY + shape.letter).toFloat, ImGuiCond.Always, 1f, 0f)
      ImGui.setTooltip(hinted.hint)
    }
  }

  /** @return the display that has them */
  private def place(): DisplayArea = {
    val area = app.middleDisplay
    shape.place(area.x + area.width - right, topOf(area), ImGui.getFontSize, camera.view)
    area
  }

  private def topOf(area: DisplayArea): Double = Math.max(area.y.toDouble, ImGui.getMainViewport.getWorkPosY)

  private def drag(input: FrameInput, x: Double, y: Double, height: Int): Unit = {
    isDragged ||= Math.hypot(x - fromX, y - fromY) > OrbitAxes.pixels
    if (isDragged) {
      input.capturesMouse = true
      grip match {
        case OrbitGrip.Zoom => camera.approach(-input.dy / OrbitCamera.pixelsToDouble)
        case OrbitGrip.Aside => camera.slide((lastX - x) / height, (y - lastY) / height)
        case OrbitGrip.Perspective => ()
        case _ => camera.turn(input.dx * camera.radiansPerPixel, -input.dy * camera.radiansPerPixel)
      }
    }
  }

  private def go(side: OrbitSide): Unit = camera.look(if (OrbitSide.of(camera.view) == side) side.opposite else side)
}


private object OrbitAxes {
  /** a hand that clicks moves less */
  private inline val pixels = 3.0
}
