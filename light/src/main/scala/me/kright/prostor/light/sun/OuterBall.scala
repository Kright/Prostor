package me.kright.prostor.light.sun

import me.kright.gametools.pga3d.geom.Pga3dSphere

/** Of balls that come one after another leaves out those within a large one that has come before: most parts of a car are within its hull,
 * and what is marked for the hull is marked for them. */
private[light] final class OuterBall {
  private var x, y, z = 0.0
  /** negative for none */
  private var r = -1.0

  def clear(): Unit = r = -1

  /** @return false if it is within the ball that is remembered */
  inline def isNew(ball: Pga3dSphere): Boolean = isNew(ball.center.x, ball.center.y, ball.center.z, ball.r)

  def isNew(centerX: Double, centerY: Double, centerZ: Double, radius: Double): Boolean = {
    val (toX, toY, toZ) = (centerX - x, centerY - y, centerZ - z)
    val square = toX * toX + toY * toY + toZ * toZ
    if (r >= radius && square <= (r - radius) * (r - radius)) return false

    // a smaller part that juts out does not take the place of the hull, another car does
    if (radius >= r || square > (r + radius) * (r + radius)) {
      x = centerX
      y = centerY
      z = centerZ
      r = radius
    }
    true
  }
}
