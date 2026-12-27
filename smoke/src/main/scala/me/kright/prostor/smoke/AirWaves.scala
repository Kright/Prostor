package me.kright.prostor.smoke

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dVector

import java.util.Random

/** The turbulence of open air: ten waves from 1 to 16 m long, each across its own way, so what they carry is neither pressed together nor drawn apart.
 * The shape of a wave is two parabolas a period and not a sine: the same to the eye, ten times cheaper, and its slope is as exact. */
private[smoke] final class AirWaves {
  private val count = 10
  /** of a wave: its way, periods a metre; its velocity, m/s; the period it begins with; periods a second */
  private val wayX, wayY, wayZ, x, y, z, start, pace = new Array[Double](count)

  /** as many times weaker up and down: the ground is near */
  private val flatness = 0.7

  {
    val random = new Random(5)

    def direction(): Pga3dVector = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm

    for (i <- 0 until count) {
      val metres = Math.pow(1.36, i)
      val way = direction()
      val across = Pga3dVector.crossRightHanded(way, direction()).normalizedByNorm * (0.34 * Math.cbrt(metres / 4))
      wayX(i) = way.x / metres
      wayY(i) = way.y / metres / flatness
      wayZ(i) = way.z / metres
      x(i) = across.x
      y(i) = across.y * flatness
      z(i) = across.z
      start(i) = random.nextDouble()
      pace(i) = 0.08 / Math.pow(metres, 0.66)
    }
  }

  /** @param strength what they are multiplied by */
  def addTo(flow: AirFlow, atX: Double, atY: Double, atZ: Double, seconds: Double, strength: Double): Unit = {
    for (i <- FastRange(count)) {
      val periods = wayX(i) * atX + wayY(i) * atY + wayZ(i) * atZ + pace(i) * seconds + start(i)
      val at = periods - Math.rint(periods)
      val aside = Math.abs(at)
      val height = 16 * at * (0.5 - aside) * strength
      val slope = (8 - 32 * aside) * strength
      flow.add(x(i) * height, y(i) * height, z(i) * height)
      flow.curlX += (wayY(i) * z(i) - wayZ(i) * y(i)) * slope
      flow.curlY += (wayZ(i) * x(i) - wayX(i) * z(i)) * slope
      flow.curlZ += (wayX(i) * y(i) - wayY(i) * x(i)) * slope
    }
  }
}
