package me.kright.prostor.examples.city

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.nature.Land
import me.kright.prostor.region.GroundPoint

import scala.collection.immutable.ArraySeq

/** A slow flight round what is worth to be seen, now lower and nearer, now higher and farther: what one sees who touches nothing.
 *
 * @param middle what is looked at
 * @param radius of the round at its mean, metres
 * @param tops   of high houses, with their height over the sea: it flies over them and not between */
final class CityTour(middle: GroundPoint, radius: Double, tops: ArraySeq[Pga3dPoint] = ArraySeq.empty, startAngle: Double = 0.6) {
  private var angle = startAngle
  private var seconds = 0.0
  private var isAway = false
  /** where the user has left the eye, and how far it has come from there */
  private var left: CityEye | Null = null
  private var share = 1.0

  def at(land: Land): CityEye = {
    val breath = Math.sin(seconds * 2 * Math.PI / CityTour.secondsOfBreath)
    val far = radius * (1 + 0.35 * breath)
    val (x, z) = (middle.x + far * Math.sin(angle), middle.z + far * Math.cos(angle))
    val floor = land.surface(middle.x, middle.z)
    val height = Math.max(Math.max(floor + 0.32 * far + 50 + 0.10 * radius * breath, land.surface(x, z) + 70), overTops(x, z))
    // not in the middle of the picture: the horizon is to be seen too
    CityEye.looking(Pga3dPoint(x, height, z), Pga3dPoint(middle.x, Math.max(floor + 0.08 * radius, height - CityTour.steepest * far), middle.z))
  }

  /** it begins to rise long before it is there */
  private def overTops(x: Double, z: Double): Double = {
    var height = Double.NegativeInfinity
    var i = 0
    while (i < tops.length) {
      val top = tops(i)
      height = Math.max(height, top.y + 45 - CityTour.fall * Math.max(0, Math.hypot(top.x - x, top.z - z) - 110))
      i += 1
    }
    height
  }

  def next(eye: CityEye, land: Land, dt: Double): CityEye = {
    if (isAway) {
      isAway = false
      left = eye
      share = 0
      // from the side where the eye is
      angle = Math.atan2(eye.place.x - middle.x, eye.place.z - middle.z)
    }
    seconds += dt
    angle += dt * 2 * Math.PI / CityTour.secondsOfRound
    share = Math.min(1, share + dt / CityTour.secondsToCome)
    val from = left
    if (from == null || share == 1) at(land) else from.mixed(at(land), MathUtil.smoothStep(0, 1, share))
  }

  /** the user has the camera */
  def leave(): Unit = isAway = true
}


private object CityTour {
  private inline val secondsOfRound = 260.0
  private inline val secondsOfBreath = 97.0
  private inline val secondsToCome = 7.0
  /** metres down for each metre ahead that it looks */
  private inline val steepest = 0.42
  /** metres down for each metre away from a high house */
  private inline val fall = 0.4
}
