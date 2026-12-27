package me.kright.prostor.sky

import me.kright.gametools.mathutil.Bisection
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.GpuStruct

/** How the air lifts what an eye sees low, after Bennett, 1982. Under the horizontal a ray goes down to its lowest place and up again, and is bent on both ways. The same is in `air_bend.glsl`.
 *
 * @param radius      of the ground
 * @param scaleHeight of the air
 * @param height      of the eye above the ground
 * @param strength    of the air on the ground, 1 is that of the formula */
private[sky] final case class AirBend(radius: Float, scaleHeight: Float, height: Float, strength: Float) derives GpuStruct {
  /** of the eye, radians */
  private def horizon: Double = -Math.atan2(Math.sqrt(height.toDouble * (2.0 * radius + height)), radius)

  /** radians that a ray is bent by which comes from `seen` radians over the horizontal, not from under the horizon */
  def bend(seen: Double): Double = {
    if (seen >= 0) bend(seen, height)
    else {
      val sine = Math.sin(seen / 2)
      val lowest = Math.max(height - (radius.toDouble + height) * 2 * sine * sine, 0)
      2 * bend(0, lowest) - bend(-seen, height)
    }
  }

  /** Where a body is seen that stands at `towards`. Under the horizon nobody sees it, but the air is still lit by it: through higher and thinner air the deeper it stands. */
  def seen(towards: Pga3dVector): Pga3dVector = {
    val standing = Math.asin(Math.clamp(towards.y, -1.0, 1.0))
    val atHorizon = bend(horizon)
    val under = horizon - atHorizon - standing
    lifted(towards, if (under > 0) atHorizon / (1 + Math.pow(under / AirBend.fading, 2)) else seenAt(standing) - standing)
  }

  /** the height of a low disc against its width: the air lifts its lower edge more
   *
   * @param seen radians over the horizontal */
  def flatness(seen: Double): Double = {
    val low = Math.max(seen, horizon)
    1 / (1 + (bend(low) - bend(low + AirBend.step)) / AirBend.step)
  }

  private def seenAt(standing: Double): Double =
    Bisection.search(from = standing + bend(horizon), to = horizon, tolerance = 1e-9)(seen => seen - bend(seen) >= standing)

  private def lifted(towards: Pga3dVector, by: Double): Pga3dVector = {
    val aside = Math.hypot(towards.x, towards.z)
    if (by == 0 || aside < 1e-9) return towards

    val up = Pga3dVector(-towards.x * towards.y / aside, aside, -towards.z * towards.y / aside)
    (towards * Math.cos(by) + up * Math.sin(by)).normalizedByNorm
  }

  private def bend(angle: Double, height: Double): Double = {
    val degrees = Math.toDegrees(angle)
    val minutes = Math.max(1 / Math.tan(Math.toRadians(degrees + 7.31 / (degrees + 4.4))), 0)
    strength * Math.exp(-height / scaleHeight) * Math.toRadians(minutes / 60)
  }
}


private[sky] object AirBend {
  /** n - 1 at 10 °C and 1010 hPa, of the formula */
  private val refractivity = 2.82e-4
  /** radians */
  private val fading = 0.016
  /** radians */
  private val step = 1e-3

  /** @param height of the eye above the ground */
  def apply(planet: Planet, height: Double): AirBend =
    AirBend(planet.radius.toFloat, planet.molecules.scaleHeight.toFloat, height.toFloat, (planet.refractivity / refractivity).toFloat)
}
