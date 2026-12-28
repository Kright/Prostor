package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.geom.Pga3dOBB

/** A box as rays ask it: `Pga3dOBB` answers the same, but makes objects, which the thread of the mixer may not. */
private[acoustics] final class BoxPlace(val box: Pga3dOBB) {
  private val center = box.center
  private val half = box.halfSize
  private val reach = half.norm
  private val (axisX, axisY, axisZ) = (box.motor.axisX, box.motor.axisY, box.motor.axisZ)

  def contains(x: Double, y: Double, z: Double): Boolean =
    Math.abs(alongX(x, y, z)) <= half.x && Math.abs(alongY(x, y, z)) <= half.y && Math.abs(alongZ(x, y, z)) <= half.z

  /** whether it surely touches no way from the one point into a ball around the other: most boxes stand somewhere else */
  def isAside(x: Double, y: Double, z: Double, toX: Double, toY: Double, toZ: Double, radius: Double): Boolean = {
    val (wayX, wayY, wayZ) = (toX - x, toY - y, toZ - z)
    val (hereX, hereY, hereZ) = (center.x - x, center.y - y, center.z - z)
    val share = Math.clamp((hereX * wayX + hereY * wayY + hereZ * wayZ) / Math.max(wayX * wayX + wayY * wayY + wayZ * wayZ, 1e-9), 0.0, 1.0)
    val (offX, offY, offZ) = (hereX - share * wayX, hereY - share * wayY, hereZ - share * wayZ)
    val least = reach + radius
    offX * offX + offY * offY + offZ * offZ > least * least
  }

  /** whether the way from one point to the other goes through it */
  def isBetween(x: Double, y: Double, z: Double, toX: Double, toY: Double, toZ: Double): Boolean = {
    val nearX = passed(alongX(x, y, z), alongX(toX, toY, toZ), half.x, isIn = true)
    val farX = passed(alongX(x, y, z), alongX(toX, toY, toZ), half.x, isIn = false)
    val nearY = passed(alongY(x, y, z), alongY(toX, toY, toZ), half.y, isIn = true)
    val farY = passed(alongY(x, y, z), alongY(toX, toY, toZ), half.y, isIn = false)
    val nearZ = passed(alongZ(x, y, z), alongZ(toX, toY, toZ), half.z, isIn = true)
    val farZ = passed(alongZ(x, y, z), alongZ(toX, toY, toZ), half.z, isIn = false)
    Math.max(Math.max(nearX, nearY), nearZ) <= Math.min(Math.min(farX, farY), farZ)
  }

  /** the share of the way, 0 to 1, after which it comes between two planes, or leaves them; if it never does, it leaves before it comes */
  private def passed(from: Double, to: Double, half: Double, isIn: Boolean): Double = {
    if (from == to) return if (Math.abs(from) <= half == isIn) 0 else 1
    val one = (-half - from) / (to - from)
    val other = (half - from) / (to - from)
    if (isIn) Math.max(0.0, Math.min(one, other)) else Math.min(1.0, Math.max(one, other))
  }

  private def alongX(x: Double, y: Double, z: Double): Double = (x - center.x) * axisX.x + (y - center.y) * axisX.y + (z - center.z) * axisX.z

  private def alongY(x: Double, y: Double, z: Double): Double = (x - center.x) * axisY.x + (y - center.y) * axisY.y + (z - center.z) * axisY.z

  private def alongZ(x: Double, y: Double, z: Double): Double = (x - center.x) * axisZ.x + (y - center.y) * axisZ.y + (z - center.z) * axisZ.z
}
