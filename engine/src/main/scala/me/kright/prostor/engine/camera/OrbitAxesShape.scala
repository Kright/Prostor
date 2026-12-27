package me.kright.prostor.engine.camera

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.given

import scala.collection.immutable.ArraySeq

/** Where the parts of [[OrbitAxes]] are, in pixels of the window, y down; as large as the letters of ImGui. */
private[engine] final class OrbitAxesShape {
  private val balls = OrbitSide.values.map(new OrbitBall(_))
  private var pixelsOfLetter, centreX, centreY, edge = 0.0

  def letter: Double = pixelsOfLetter

  def x: Double = centreX

  def y: Double = centreY

  /** of the disc */
  def radius: Double = 3.4 * letter

  def ballRadius: Double = 0.75 * letter

  def buttonRadius: Double = 1.15 * letter

  def buttonX: Double = edge - 0.6 * letter - buttonRadius

  def buttonY(button: OrbitGrip): Double = centreY + radius + (1.4 + 2.6 * (button.ordinal - OrbitGrip.Zoom.ordinal)) * letter

  /** what is farther from the eye first */
  def fromFar: ArraySeq[OrbitBall] = ArraySeq.unsafeWrapArray(balls.sortBy(_.near))

  /** @param right the edge that it stands at
   *  @param top   of the picture */
  def place(right: Double, top: Double, letter: Double, view: OrbitView): Unit = {
    pixelsOfLetter = letter
    edge = right
    centreX = right - 0.6 * letter - radius
    centreY = top + 0.6 * letter + radius
    val pose = view.pose
    val reach = radius - ballRadius
    for (ball <- balls) {
      val way = OrbitAxesShape.axes(ball.side.axis) * ball.side.sign.toDouble
      ball.x = centreX - way.antiDotI(pose.axisX) * reach
      ball.y = centreY - way.antiDotI(pose.axisY) * reach
      ball.near = -way.antiDotI(pose.axisZ)
    }
  }

  /** the middle of a part */
  def placeOf(grip: OrbitGrip): (x: Double, y: Double) = {
    val side = grip.side
    if (side != null) (x = balls(side.ordinal).x, y = balls(side.ordinal).y)
    else if (grip == OrbitGrip.Around) (x = centreX, y = centreY)
    else (x = buttonX, y = buttonY(grip))
  }

  /** the nearest to the eye of those there; null for none */
  def at(x: Double, y: Double): OrbitGrip | Null = {
    val found = fromFar.findLast(ball => Math.hypot(x - ball.x, y - ball.y) <= ballRadius)
    if (found.isDefined) OrbitGrip.at(found.get.side)
    else if (Math.hypot(x - centreX, y - centreY) <= radius) OrbitGrip.Around
    else OrbitAxesShape.buttons.find(button => Math.hypot(x - buttonX, y - buttonY(button)) <= buttonRadius).orNull
  }
}


private[engine] object OrbitAxesShape {
  val buttons: ArraySeq[OrbitGrip] = ArraySeq(OrbitGrip.Zoom, OrbitGrip.Aside, OrbitGrip.Perspective)
  private val axes = Array(Pga3dVector(1, 0, 0), Pga3dVector(0, 1, 0), Pga3dVector(0, 0, 1))
}


/** An end of an axis in [[OrbitAxesShape]].
 *
 * @param side from which the eye looks at it */
private[engine] final class OrbitBall(val side: OrbitSide) {
  var x, y = 0.0
  /** 1 for one that points at the eye, -1 for one that points away */
  var near = 0.0
}
