package me.kright.prostor.tone

import me.kright.prostor.view.Illuminance

/** The colour of a light without its brightness, as cones see it: binary logarithms of their ratios, by CAT16, 0 and 0 for the white of a screen, D65. What
 * shines by heat, the sun through any air and the sky lie near one line, [[LightColor.longsOfShorts]]. It is changed in place, for a frame allocates nothing.
 *
 * @param longs  of the red-sensitive to the green-sensitive ones: 0.24 for a sun 3 degrees high, -0.06 for a blue sky
 * @param shorts of the blue-sensitive ones to them: -1 and 0.5 */
final class LightColor(var longs: Double = 0, var shorts: Double = 0) {
  def set(other: LightColor): Unit = set(other.longs, other.shorts)

  def set(longs: Double, shorts: Double): Unit = {
    this.longs = longs
    this.shorts = shorts
  }

  /** as `lights` of an `Environment` have it; no light, as that of a sun under the horizon, changes nothing */
  def set(light: Illuminance): Unit = {
    val (long, medium, short) = (LightColor.cone(0, light), LightColor.cone(1, light), LightColor.cone(2, light))
    if (long > 0 && medium > 0 && short > 0) set(longs = LightColor.log2(long / medium), shorts = LightColor.log2(short / medium))
  }

  /** a share of the way to another one */
  def approach(other: LightColor, share: Double): Unit = set(longs + (other.longs - longs) * share, shorts + (other.shorts - shorts) * share)

  /** that of a screen */
  def isWhite: Boolean = longs == 0 && shorts == 0

  /** What the three cones are multiplied by for what is white in this light to become white and to stay as bright. One by one, for a frame allocates nothing. */
  def gainOfLongs: Double = gainOfMediums / Math.pow(2, longs)
  def gainOfShorts: Double = gainOfMediums / Math.pow(2, shorts)
  def gainOfMediums: Double =
    LightColor.luminances(0) * Math.pow(2, longs) + LightColor.luminances(1) + LightColor.luminances(2) * Math.pow(2, shorts)
}


object LightColor {
  /** `longs` for each of `shorts` of what shines by heat, of the sun and of the sky */
  inline val longsOfShorts = -0.17

  /** null for one without light */
  def of(light: Illuminance): LightColor | Null = {
    val color = new LightColor(Double.NaN, Double.NaN)
    color.set(light)
    if (color.longs.isNaN) null else color
  }

  /** Rows: colours of Rec. 709 into the cones of CAT16 (Li et al., 2017), each of which sees 1 in white. Bradford would do as well for a picture, but there lights lie
   * 0.106 off their line, rms, and here 0.039. */
  val cones: Array[Double] = Array(
    0.31033706, 0.61744934, 0.07221360,
    0.15128987, 0.76472784, 0.08398229,
    0.02578509, 0.13629045, 0.83792446)

  /** back */
  val colors: Array[Double] = Array(
    5.31376940, -4.28532403, -0.02844537,
    -1.05208438, 2.17989784, -0.12781346,
    0.00760575, -0.22269526, 1.21508951)

  /** of what one cone alone would see */
  private val luminances: Array[Double] = Array.tabulate(3)(i => Illuminance.luminance(colors(i), colors(3 + i), colors(6 + i)))

  private def cone(row: Int, light: Illuminance): Double = cones(3 * row) * light.r + cones(3 * row + 1) * light.g + cones(3 * row + 2) * light.b

  private[tone] def log2(x: Double): Double = Math.log(x) / Math.log(2)
}
