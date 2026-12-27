package me.kright.prostor.smoke

import me.kright.gametools.pga3d.Pga3dVector

/** What is worked out anew for each puff or each step: an object every time would be too many. */
private[smoke] final class MutableVector {
  var x, y, z = 0.0

  def set(toX: Double, toY: Double, toZ: Double): Unit = {
    x = toX
    y = toY
    z = toZ
  }

  def set(to: Pga3dVector): Unit = set(to.x, to.y, to.z)

  def add(alongX: Double, alongY: Double, alongZ: Double): Unit = set(x + alongX, y + alongY, z + alongZ)

  def dot(otherX: Double, otherY: Double, otherZ: Double): Double = x * otherX + y * otherY + z * otherZ
}
