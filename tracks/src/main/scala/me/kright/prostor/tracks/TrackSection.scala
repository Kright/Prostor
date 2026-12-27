package me.kright.prostor.tracks

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/** What a strip is across at one place. Written over and over, so it is all numbers and makes no objects. */
private[tracks] final class TrackSection {
  // the middle
  var x, y, z = 0.0
  // from the middle to the left edge
  var leftX, leftY, leftZ = 0.0
  // of the ground, unit
  var upX, upY, upZ = 0.0
  // to here from the section before, unit
  private var wayX, wayY, wayZ = 0.0
  /** along the picture */
  var along = 0.0
  /** 0 to 1 */
  var strength = 0.0
  /** when it was made, by the clock of the tracks */
  var seconds = 0.0

  /** on the ground, as wide as nothing */
  def put(place: Pga3dPoint, up: Pga3dVector, seconds: Double): Unit = {
    x = place.x
    y = place.y
    z = place.z
    val length = up.norm
    upX = up.x / length
    upY = up.y / length
    upZ = up.z / length
    setLeft(0, 0, 0)
    along = 0
    strength = 0
    this.seconds = seconds
  }

  def distanceTo(other: TrackSection): Double = {
    val (dx, dy, dz) = (x - other.x, y - other.y, z - other.z)
    Math.sqrt(dx * dx + dy * dy + dz * dz)
  }

  /** Its way is the one from there.
   *
   * @return metres */
  def comeFrom(other: TrackSection): Double = {
    val metres = distanceTo(other)
    val scale = 1 / Math.max(metres, 1e-9)
    wayX = (x - other.x) * scale
    wayY = (y - other.y) * scale
    wayZ = (z - other.z) * scale
    metres
  }

  def takeWay(of: TrackSection): Unit = {
    wayX = of.wayX
    wayY = of.wayY
    wayZ = of.wayZ
  }

  /** of the angle between the ways */
  def cosineOfWays(other: TrackSection): Double = wayX * other.wayX + wayY * other.wayY + wayZ * other.wayZ

  def cosineOfNormals(other: TrackSection): Double = upX * other.upX + upY * other.upY + upZ * other.upZ

  /** square to the way of `next` */
  def turnTo(next: TrackSection, half: Double): Unit = turn(next.wayX, next.wayY, next.wayZ, half)

  /** square to the mean of its way and that of `next`, as wide as it was */
  def turnBetween(next: TrackSection): Unit =
    turn(wayX + next.wayX, wayY + next.wayY, wayZ + next.wayZ, Math.sqrt(leftX * leftX + leftY * leftY + leftZ * leftZ))

  def copyFrom(other: TrackSection): Unit = {
    x = other.x
    y = other.y
    z = other.z
    setLeft(other.leftX, other.leftY, other.leftZ)
    upX = other.upX
    upY = other.upY
    upZ = other.upZ
    takeWay(other)
    along = other.along
    strength = other.strength
    seconds = other.seconds
  }

  /** @param half of the width */
  private def turn(x: Double, y: Double, z: Double, half: Double): Unit = {
    val (toX, toY, toZ) = (upY * z - upZ * y, upZ * x - upX * z, upX * y - upY * x)
    val scale = half / Math.max(Math.sqrt(toX * toX + toY * toY + toZ * toZ), 1e-9)
    setLeft(toX * scale, toY * scale, toZ * scale)
  }

  private def setLeft(x: Double, y: Double, z: Double): Unit = {
    leftX = x
    leftY = y
    leftZ = z
  }
}
