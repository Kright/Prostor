package me.kright.prostor.editor

import imgui.ImGui
import me.kright.prostor.engine.ProstorApp
import org.lwjgl.glfw.GLFW.*

/** The left button on the picture: a click where it goes up near where it went down, else a rectangle. */
private[editor] final class ChoosingMouse(app: ProstorApp) {
  /** B: the next rectangle begins wherever the button goes down, over a handle too */
  var awaitsRectangle = false
  private var isDown = false
  private var isWide = false
  private var ended: ChoosingEnd | Null = null

  /** where the button went down */
  var fromX, fromY = 0.0

  /** what has ended in this turn, null for nothing */
  def end: ChoosingEnd | Null = ended

  /** keys belong to it: Esc gives it up */
  def isBusy: Boolean = awaitsRectangle || isDown

  def giveUp(): Unit = {
    awaitsRectangle = false
    isDown = false
  }

  /** once a frame
   *
   * @param isFree a button that goes down here is not for something else */
  def follow(isFree: Boolean): Unit = {
    val input = app.input
    val left = input.mouseButtons
    ended = null
    if (input.wasPressed(GLFW_KEY_ESCAPE) || left.wasPressed(GLFW_MOUSE_BUTTON_RIGHT)) giveUp()
    else if (isDown) {
      isWide ||= Math.hypot(input.x - fromX, input.y - fromY) > ChoosingMouse.pixels
      if (!left.isDown(GLFW_MOUSE_BUTTON_LEFT)) {
        ended = if (isWide) ChoosingEnd.Rectangle else ChoosingEnd.Click
        giveUp()
      }
    } else if (left.wasPressed(GLFW_MOUSE_BUTTON_LEFT) && (isFree || awaitsRectangle)) {
      isDown = true
      isWide = false
      fromX = input.x
      fromY = input.y
    }
  }

  /** the rectangle while it is drawn, between `nextFrame` and `draw` */
  def draw(): Unit = if (isDown && isWide) {
    val input = app.input
    val list = ImGui.getBackgroundDrawList
    val share = app.windowShare.toFloat
    val (left, top) = (Math.min(fromX, input.x).toFloat * share, Math.min(fromY, input.y).toFloat * share)
    val (right, bottom) = (Math.max(fromX, input.x).toFloat * share, Math.max(fromY, input.y).toFloat * share)
    list.addRectFilled(left, top, right, bottom, ChoosingMouse.inside)
    list.addRect(left, top, right, bottom, ChoosingMouse.edge)
  }
}


/** of a press of the left button */
private[editor] enum ChoosingEnd {
  case Click, Rectangle
}


private[editor] object ChoosingEnd {
  given CanEqual[ChoosingEnd | Null, ChoosingEnd | Null] = CanEqual.derived
}


private object ChoosingMouse {
  /** a hand that clicks moves less */
  private inline val pixels = 4.0
  /** alpha, blue, green, red */
  private inline val inside = 0x20ffffff
  private inline val edge = 0xc0ffffff
}
