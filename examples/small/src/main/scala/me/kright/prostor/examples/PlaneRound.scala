package me.kright.prostor.examples

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/** Where a small plane is that flies round a listener at the origin, who looks along +z: a turn at the height of the ears, then over the head to behind and the same way back. */
object PlaneRound {
  /** seconds */
  val turn = 16.0
  val over = 7.0
  /** after so many seconds it begins again */
  val whole: Double = turn + 2 * over
  private val metres = 4.0

  /** from the ears */
  def at(seconds: Double): Pga3dVector = {
    val t = seconds % whole
    if (t < turn) {
      val angle = 2 * Math.PI * t / turn
      Pga3dVector(-metres * Math.sin(angle), 0, metres * Math.cos(angle))
    } else {
      val angle = Math.PI * (1 - Math.abs(t - turn - over) / over)
      Pga3dVector(0, metres * Math.sin(angle), metres * Math.cos(angle))
    }
  }

  /** for who has their eyes shut, to be compared with after */
  def words(from: Pga3dVector): String = {
    val up = Math.toDegrees(Math.asin(from.y / from.norm))
    if (up > 67.5) return "above you"
    val sides = Vector("ahead", "ahead, to the right", "to the right", "behind, to the right", "behind", "behind, to the left", "to the left", "ahead, to the left")
    val side = sides(Math.floorMod(Math.round(Math.atan2(-from.x, from.z) / (Math.PI / 4)).toInt, sides.size))
    if (up > 22.5) s"$side and above" else side
  }
}
