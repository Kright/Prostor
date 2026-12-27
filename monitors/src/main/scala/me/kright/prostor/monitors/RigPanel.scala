package me.kright.prostor.monitors

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.prostor.view.{DisplayArea, Displays}

import scala.collection.immutable.ArraySeq

/** All a player tells of the screen, in one place: how far the window goes over the desk, the field of view, and a [[MonitorRig]] by a ruler while it is looked through. `MonitorChart` of
 * `prostor-tone` is the picture to check it by.
 *
 * The field of view and the place of the eyes are two ways to say one thing, so moving either changes the picture, and the panel tells for what distance that is right.
 *
 * @param of null for numbers alone, without a window */
final class RigPanel(of: DeskWindow | Null) {
  import RigPanel.*

  private val fov = new NumberRow("vertical FOV, °", "field of view of the middle picture, from its top to its bottom:\na wide one shows more, and all of it smaller than in life",
    degree, 10, 150, fine = 0.5, coarse = 5)
  private val distance = new NumberRow("viewing distance, cm", "from your eyes to the picture, by a tape measure;\nthe picture becomes wider as you come nearer", unit = 0.01, 10, 300, fine = 0.5, coarse = 5)
  private val size = new NumberRow("monitor size, inches", "from corner to corner, as on its box;\nwhat the system tells is often wrong", unit = 1, 10, 65, fine = 0.1, coarse = 1)
  private val turn = new NumberRow("side monitor angle, °", "towards you; 0 is in line with the middle one", degree, 0, 85, fine = 0.5, coarse = 5)
  private val leftTurn = new NumberRow("left monitor angle, °", "towards you; 0 is in line with the middle one", degree, 0, 85, fine = 0.5, coarse = 5)
  private val rightTurn = new NumberRow("right monitor angle, °", "towards you; 0 is in line with the middle one", degree, 0, 85, fine = 0.5, coarse = 5)
  private val frame = new NumberRow("bezel width, mm", "the frame beside the picture of one monitor, with what stays black:\ntwo of them are between two pictures", unit = 0.001, 0, 50, fine = 0.5, coarse = 5)
  private val up = new NumberRow("eye height, cm", "above the middle of the middle monitor; below it less than 0", unit = 0.01, -50, 50, fine = 0.5, coarse = 5)
  private val right = new NumberRow("eyes to the right, cm", "of the middle of the middle monitor", unit = 0.01, -50, 50, fine = 0.5, coarse = 5)
  private val hidden = new NumberRow("bezel correction, pixels", "what the driver hides between two pictures, if it corrects frames", unit = 1, 0, 400, fine = 1, coarse = 10)
  /** sides that differ are told one by one, others only if the player wants it */
  private var isEachSide = false
  /** once it was other than `Auto`: the row does not go from under the mouse */
  private var isCountTold = false
  /** in this [[draw]] */
  private var told = MonitorRig()

  /** Inside a window of ImGui.
   *
   * @param rig     as it was told till now
   * @param windows from left to right: one, or three with a monitor each
   * @param fovY    what the program gives to `displaysAt`; null if it looks by `displays`
   * @return as it is told now */
  def draw(rig: MonitorRig, windows: ArraySeq[DisplayArea], fovY: Double | Null = null, isOverThree: Boolean = of != null && of.isOverThree): MonitorRig = {
    told = rig
    val isOneWindow = windows.size == 1
    if (of != null) drawDesk(of, isOneWindow)
    if (rig.count != MonitorCount.Auto) isCountTold = true
    // an ordinary desk has one picture or three by where the window lies, which is told above
    if (isOneWindow && (isCountTold || of == null || of.desk.isJoined)) drawCount(isOverThree)
    ImGui.separator()

    val displays = seenBy(windows, isOverThree)(rig => if (fovY == null) rig.displays(windows, isOverThree) else rig.displaysAt(fovY, windows, isOverThree))
    val isThree = displays.screens.size == 3
    val middle = displays.screens(displays.screens.size / 2)
    drawEyes(isThree, middle)
    drawMonitor(isThree, middle)
    // they can be told before the window goes over three, if it can
    if (isThree || (rig.count != MonitorCount.One && (of == null || of.refusal == null))) drawSides(isOneWindow)
    if (ImGui.button("reset")) told = if (of == null) MonitorRig() else of.desk.guess
    ImGui.setItemTooltip("the usual numbers of the program and of a desk")
    val inLife = seenBy(windows, isOverThree)(_.copy(scaleOfOne = null, scaleOfThree = null).displays(windows, isOverThree))
    drawSeen(inLife, SeenMonitor.of(middle).angle, SeenMonitor.angleOfAll(displays))
    drawFromAbove(inLife, scale = middle.center.z / inLife.screens(inLife.screens.size / 2).center.z)
    told
  }

  /** @param look through a rig that hides what the driver does */
  private def seenBy(windows: ArraySeq[DisplayArea], isOverThree: Boolean)(look: MonitorRig => Displays): Displays = look(if (of == null) told else of.shown(told))

  private def drawDesk(of: DeskWindow, isOneWindow: Boolean): Unit = {
    ImGui.textUnformatted(of.desk.text)
    if (isOneWindow) {
      val spread = of.spread
      if (ImGui.radioButton("windowed", spread == WindowSpread.Window)) of.spread = WindowSpread.Window
      ImGui.sameLine()
      if (ImGui.radioButton("full screen", spread == WindowSpread.Monitor)) of.spread = WindowSpread.Monitor
      val refusal = of.refusal
      ImGui.sameLine()
      ImGui.beginDisabled(refusal != null)
      if (ImGui.radioButton("triple screen", spread == WindowSpread.Three)) of.spread = WindowSpread.Three
      ImGui.endDisabled()
      if (refusal != null) {
        ImGui.pushTextWrapPos(0f)
        ImGui.textUnformatted(refusal)
        ImGui.popTextWrapPos()
      }
    }
  }

  private def drawCount(isOverThree: Boolean): Unit = {
    def choice(name: String, count: MonitorCount): Unit = {
      ImGui.sameLine()
      if (ImGui.radioButton(name, told.count == count)) told = told.copy(count = count)
    }

    ImGui.alignTextToFramePadding()
    ImGui.textUnformatted("monitors")
    choice("one", MonitorCount.One)
    choice("three", MonitorCount.Three)
    choice(if (isOverThree) "auto: three" else "auto: one", MonitorCount.Auto)
  }

  /** @param middle as it is looked through now */
  private def drawEyes(isThree: Boolean, middle: Pga3dRectangle): Unit = {
    val halfHeight = middle.halfUp.norm
    val scale = middle.center.z / told.distance
    val angle = 2 * Math.atan(halfHeight / middle.center.z)
    val asked = fov.draw(angle)
    if (asked != angle) told = told.withScale(isThree, Math.clamp(told.scaleAt(asked, halfHeight), MonitorRig.leastScale, MonitorRig.greatestScale))

    ImGui.alignTextToFramePadding()
    val isInLife = Math.abs(scale - 1) < 0.005
    ImGui.textUnformatted {
      if (isInLife) "right for your eyes: all is as large as in life"
      else f"right for eyes at ${100 * middle.center.z}%.0f cm: all is ${if (scale < 1) 1 / scale else scale}%.1f times ${if (scale < 1) "smaller" else "larger"} than in life"
    }
    ImGui.sameLine()
    ImGui.beginDisabled(isInLife)
    if (ImGui.button("true size")) told = told.withScale(isThree, 1)
    ImGui.endDisabled()
    ImGui.setItemTooltip("the field of view that a window of this size has from where you sit")

    val away = distance.draw(told.distance)
    if (away != told.distance) told = told.withScale(isThree, scale).copy(distance = away)
    told = told.copy(eyesUp = up.draw(told.eyesUp), eyesRight = Math.clamp(right.draw(told.eyesRight), -told.mostAside, told.mostAside))
  }

  private def drawMonitor(isThree: Boolean, middle: Pga3dRectangle): Unit = {
    // the rig itself does not know the shape
    val aspect = middle.halfRight.norm / middle.halfUp.norm
    val inches = MonitorRig.inchesOf(told.width, aspect)
    val asked = size.draw(inches)
    if (asked != inches) {
      val width = Math.clamp(MonitorRig.widthOf(asked, aspect), MonitorRig.leastWidth, MonitorRig.greatestWidth)
      val scale = middle.center.z / told.distance
      told = told.withScale(isThree, scale).copy(width = width, eyesRight = Math.clamp(told.eyesRight, -MonitorRig.mostAside(width), MonitorRig.mostAside(width)))
    }
  }

  private def drawSides(isOneWindow: Boolean): Unit = {
    if (told.leftTurn != told.rightTurn) isEachSide = true
    if (isEachSide) told = told.copy(leftTurn = leftTurn.draw(told.leftTurn), rightTurn = rightTurn.draw(told.rightTurn))
    else {
      val both = turn.draw(told.leftTurn)
      told = told.copy(leftTurn = both, rightTurn = both)
    }
    ImGui.sameLine()
    if (ImGui.checkbox("each", isEachSide)) {
      isEachSide = !isEachSide
      if (!isEachSide) told = told.copy(rightTurn = told.leftTurn)
    }
    ImGui.setItemTooltip("the two sides stand at angles of their own")
    told = told.copy(frame = frame.draw(told.frame))
    // of monitors apart no driver hides anything
    val mayHide = of == null || of.desk.isJoined || (of.desk.row.isEmpty && told.count == MonitorCount.Three)
    if (isOneWindow && mayHide) told = told.copy(hiddenPixels = Math.round(hidden.draw(told.hiddenPixels)).toInt)
  }

  /** what follows from the numbers, to be compared with a tape measure
   *
   * @param inLife    the desk as it is
   * @param angle     how wide the middle picture is seen, and `angleOfAll` all of them, by the field of view */
  private def drawSeen(inLife: Displays, angle: Double, angleOfAll: Double): Unit = {
    val screens = inLife.screens
    val middle = screens(screens.size / 2)
    val ofAll = if (screens.size == 1) "" else f", all three ${Math.toDegrees(angleOfAll)}%.0f"
    ImGui.textUnformatted(f"a picture is ${200 * middle.halfRight.norm}%.0f x ${200 * middle.halfUp.norm}%.0f cm, seen ${Math.toDegrees(angle)}%.0f degrees wide$ofAll")
    if (screens.size == 3) for ((name, side) <- ArraySeq("left" -> screens(0), "right" -> screens(2))) {
      val seen = SeenMonitor.of(side)
      ImGui.textUnformatted(f"$name: ${100 * seen.toMiddle}%.0f cm to its middle, the eyes ${100 * Math.abs(seen.right)}%.0f cm to the ${if (seen.right > 0) "right" else "left"} of it")
    }
  }

  /** the desk as seen from the ceiling, with the eyes, and with a ring where the picture is right for them, if that is elsewhere
   *
   * @param scale of the picture */
  private def drawFromAbove(inLife: Displays, scale: Double): Unit = {
    val (screens, eyes) = (inLife.screens, inLife.head)
    val rightFor = eyes + (screens(screens.size / 2).center - eyes) * (1 - scale)
    // with their frames
    val bodies = screens.map { screen =>
      val frame = screen.halfRight.normalizedByNorm * told.frame
      (from = screen.pointAt(-1, 0) - frame, to = screen.pointAt(1, 0) + frame)
    }
    val edges = bodies.flatMap(body => ArraySeq(body.from, body.to))
    val (left, right) = (edges.map(_.x).max, edges.map(_.x).min)
    val (width, height) = (240f, 110f)
    val (x, y) = (ImGui.getCursorScreenPosX, ImGui.getCursorScreenPosY)
    ImGui.dummy(width, height)
    val far = Math.max(edges.map(_.z).max, 0.01)
    val near = Math.min(edges.map(_.z).min, 0.0)
    val pixels = Math.min((width - 16) / (left - right), (height - 16) / (far - near))

    def acrossOf(point: Pga3dPoint): Float = (x + width / 2 + ((left + right) / 2 - point.x) * pixels).toFloat
    def downOf(point: Pga3dPoint): Float = (y + 8 + (far - point.z) * pixels).toFloat
    def line(from: Pga3dPoint, to: Pga3dPoint, color: Int, thickness: Float): Unit =
      ImGui.getWindowDrawList.addLine(acrossOf(from), downOf(from), acrossOf(to), downOf(to), color, thickness)

    for (screen <- screens; side <- ArraySeq(-1, 1)) line(rightFor, screen.pointAt(side, 0), dim, thickness = 1)
    for (body <- bodies) line(body.from, body.to, dim, thickness = 3)
    for (screen <- screens) line(screen.pointAt(-1, 0), screen.pointAt(1, 0), bright, thickness = 3)
    ImGui.getWindowDrawList.addCircle(acrossOf(rightFor), downOf(rightFor), 4, bright)
    ImGui.getWindowDrawList.addCircleFilled(acrossOf(eyes), downOf(eyes), 4, bright)
  }
}


private object RigPanel {
  private val degree = Math.PI / 180
  // numbers and no call of `ImGui`, which would load its library before the first `ImGuiPanels` has said from where
  private inline val bright = 0xffe6e6e6
  private inline val dim = 0xff737373
}
