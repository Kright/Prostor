package me.kright.prostor.scenery.houses

import me.kright.gametools.mathutil.MathUtil
import me.kright.prostor.vulkan.struct.GpuStruct

/** @param lit   the share of the rooms where somebody is up and has light, 0 to 1
 * @param shops that of shops and halls
 * @param nits  cd/m² of a wall in such a room; more at dusk, for the eye is not used to the dark yet
 * @param sights cd/m² of a white wall in the light of the lamps before churches, castles and monuments, near to them */
final case class HouseLight(lit: Float, shops: Float, nits: Float, sights: Float) derives CanEqual, GpuStruct


object HouseLight {
  private val beforeSights = 2.6
  val day: HouseLight = HouseLight(0, 0, 0, 0)

  /** Lights come on as it grows dark and go out as people go to bed.
   *
   * @param lux of the sun or the moon on what looks at it */
  def of(solarHour: Double, lux: Double): HouseLight = {
    val dusk = MathUtil.smoothStep(Math.clamp((11 - Math.log(Math.max(lux, 1)) / Math.log(2)) / 5, 0.0, 1.0))
    val sinceNoon = (solarHour + 12) % 24
    val awake = 0.06 + 0.31 * (1 - MathUtil.smoothStep(Math.clamp((sinceNoon - 9.5) / 4, 0.0, 1.0))) + 0.3 * MathUtil.smoothStep(Math.clamp((sinceNoon - 17) / 2, 0.0, 1.0))
    // they are put out after midnight
    val late = MathUtil.smoothStep(Math.clamp((sinceNoon - 12.5) / 0.5, 0.0, 1.0))
    HouseLight(lit = (dusk * Math.min(awake, 0.45)).toFloat, shops = (dusk * (if (sinceNoon < 9) 0.9 else if (sinceNoon < 11) 0.6 else 0.3)).toFloat, nits = (5.0 + 3.0 * Math.clamp(Math.log(Math.max(lux, 1)) / Math.log(500), 0.0, 1.0)).toFloat,
      sights = (HouseLight.beforeSights * dusk * (1 - late)).toFloat)
  }
}
