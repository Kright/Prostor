package me.kright.prostor.engine.camera

import imgui.{ImDrawList, ImGui}
import me.kright.prostor.engine.handle.HandleShapes
import me.kright.prostor.engine.given
import me.kright.prostor.view.LineColor

/** [[OrbitAxes]] by the shapes of ImGui. */
private object OrbitAxesPaint {
  /** alpha, blue, green, red */
  private inline val white = 0xffffffff
  private inline val black = 0xff000000
  private inline val shadow = 0xb0000000
  private inline val discColor = 0x28ffffff
  private inline val buttonColor = 0x70303030
  private inline val litButtonColor = 0xb0606060
  private inline val iconColor = 0xffd8d8d8

  def drawAxes(list: ImDrawList, shape: OrbitAxesShape, under: OrbitGrip | Null, isFlat: Boolean): Unit = {
    val (x, y, letter) = (shape.x.toFloat, shape.y.toFloat, shape.letter.toFloat)
    if (under != null && !OrbitAxesShape.buttons.contains(under)) list.addCircleFilled(x, y, shape.radius.toFloat, discColor)
    for (ball <- shape.fromFar) {
      val color = HandleShapes.paints(ball.side.axis)
      val bright = 0.78 + 0.22 * ball.near
      val (ballX, ballY, radius) = (ball.x.toFloat, ball.y.toFloat, shape.ballRadius.toFloat)
      val isLit = under == OrbitGrip.at(ball.side)
      val name = s"${if (ball.side.sign < 0) "-" else ""}${"XYZ".charAt(ball.side.axis)}"
      if (ball.side.sign > 0) {
        list.addLine(x, y, ballX, ballY, rgba(color, bright, 1), 0.16f * letter)
        list.addCircleFilled(ballX, ballY, radius, rgba(color, bright, 1))
        drawMiddle(list, ballX, ballY, name, if (isLit) white else black)
      } else {
        list.addCircleFilled(ballX, ballY, radius, rgba(color, 0.35 * bright, 0.55))
        list.addCircle(ballX, ballY, radius - 0.05f * letter, rgba(color, bright, 1), 0, 0.1f * letter)
        if (isLit) drawMiddle(list, ballX, ballY, name, white)
      }
    }
    for (button <- OrbitAxesShape.buttons) {
      val (buttonX, buttonY) = (shape.buttonX.toFloat, shape.buttonY(button).toFloat)
      list.addCircleFilled(buttonX, buttonY, shape.buttonRadius.toFloat, if (under == button) litButtonColor else buttonColor)
      button match {
        case OrbitGrip.Zoom => drawLens(list, buttonX, buttonY, letter)
        case OrbitGrip.Aside => drawHand(list, buttonX, buttonY, letter)
        case _ => drawFloor(list, buttonX, buttonY, letter, narrowing = if (isFlat) 1 else 0.45f)
      }
    }
  }

  /** two lines from a place downwards */
  def drawText(list: ImDrawList, x: Double, y: Double, first: String, second: String): Unit = {
    drawShadowed(list, x.toFloat, y.toFloat, first)
    if (second.nonEmpty) drawShadowed(list, x.toFloat, y.toFloat + 1.3f * ImGui.getFontSize, second)
  }

  private def drawShadowed(list: ImDrawList, x: Float, y: Float, text: String): Unit = {
    list.addText(x + 1, y + 1, shadow, text)
    list.addText(x, y, white, text)
  }

  private def drawMiddle(list: ImDrawList, x: Float, y: Float, text: String, color: Int): Unit =
    list.addText(x - 0.5f * ImGui.calcTextSizeX(text), y - 0.5f * ImGui.calcTextSizeY(text), color, text)

  private def drawLens(list: ImDrawList, x: Float, y: Float, letter: Float): Unit = {
    val (glassX, glassY, radius, width) = (x - 0.12f * letter, y - 0.12f * letter, 0.42f * letter, 0.12f * letter)
    list.addCircle(glassX, glassY, radius, iconColor, 0, width)
    list.addLine(glassX + 0.7f * radius, glassY + 0.7f * radius, x + 0.55f * letter, y + 0.55f * letter, iconColor, 1.5f * width)
    list.addLine(glassX - 0.5f * radius, glassY, glassX + 0.5f * radius, glassY, iconColor, width)
    list.addLine(glassX, glassY - 0.5f * radius, glassX, glassY + 0.5f * radius, iconColor, width)
  }

  private def drawHand(list: ImDrawList, x: Float, y: Float, letter: Float): Unit = {
    def finger(fromX: Double, fromY: Double, toX: Double, toY: Double): Unit = {
      val (ax, ay, bx, by, half) = (x + fromX.toFloat * letter, y + fromY.toFloat * letter, x + toX.toFloat * letter, y + toY.toFloat * letter, 0.075f * letter)
      list.addLine(ax, ay, bx, by, iconColor, 2 * half)
      list.addCircleFilled(bx, by, half, iconColor)
    }

    finger(-0.26, 0.1, -0.3, -0.35)
    finger(-0.09, 0.1, -0.1, -0.5)
    finger(0.08, 0.1, 0.1, -0.5)
    finger(0.25, 0.1, 0.3, -0.35)
    finger(-0.2, 0.4, -0.55, 0.02)
    list.addRectFilled(x - 0.335f * letter, y + 0.02f * letter, x + 0.325f * letter, y + 0.55f * letter, iconColor, 0.2f * letter)
  }

  /** three by three squares, as the eye has them now
   *
   * @param narrowing how wide the far edge is to the near one */
  private def drawFloor(list: ImDrawList, x: Float, y: Float, letter: Float, narrowing: Float): Unit = {
    val (half, width) = (0.52f * letter, 0.1f * letter)
    // the rows of a floor that goes away are lower the farther they are
    def at(across: Float, away: Float): (x: Float, y: Float) = {
      val share = narrowing / (narrowing + (1 - narrowing) * (1 - away))
      val nearness = 1 - away * (if (narrowing == 1) 1 else share)
      (x = x + across * half * (narrowing + (1 - narrowing) * nearness), y = y + half * (2 * nearness - 1) * (if (narrowing == 1) 1 else 0.8f))
    }

    for (i <- 0 to 3) {
      val (left, right) = (at(-1, i / 3f), at(1, i / 3f))
      list.addLine(left.x, left.y, right.x, right.y, iconColor, width)
      val (near, far) = (at(2 * i / 3f - 1, 0), at(2 * i / 3f - 1, 1))
      list.addLine(near.x, near.y, far.x, far.y, iconColor, width)
    }
  }

  /** @param bright 1 for the colour itself */
  private def rgba(color: LineColor, bright: Double, opacity: Double): Int = {
    def dimmed(shift: Int): Int = Math.round((color.rgba >> shift & 255) * bright).toInt << shift
    Math.round(255 * opacity).toInt << 24 | dimmed(16) | dimmed(8) | dimmed(0)
  }
}
