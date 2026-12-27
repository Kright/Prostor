package me.kright.prostor.engine

/** The mouse of a drag: while Shift is down it goes a tenth of the way, and nothing jumps when Shift goes down or up. In pixels of `FrameInput.x` and `y`. */
private[engine] final class FineMouse {
  /** where it counts as being */
  var x, y = 0.0
  private var isFine = false
  // where the mouse was, and where it counted as being, when Shift was last pressed or let go
  private var fromX, fromY, asX, asY = 0.0
  private var lastX, lastY = 0.0

  def begin(input: FrameInput): Unit = begin(input, input.x, input.y)

  /** @param x, y where it counts as being now */
  def begin(input: FrameInput, x: Double, y: Double): Unit = {
    this.x = x
    this.y = y
    isFine = false
    fromX = input.x
    fromY = input.y
    asX = x
    asY = y
    lastX = input.x
    lastY = input.y
  }

  def follow(input: FrameInput): Unit = {
    if (isFine != input.isShiftDown) {
      isFine = !isFine
      fromX = lastX
      fromY = lastY
      asX = x
      asY = y
    }
    lastX = input.x
    lastY = input.y
    x = if (isFine) asX + (lastX - fromX) * FineMouse.share else lastX + (asX - fromX)
    y = if (isFine) asY + (lastY - fromY) * FineMouse.share else lastY + (asY - fromY)
  }
}


private[engine] object FineMouse {
  private inline val share = 0.1
}
