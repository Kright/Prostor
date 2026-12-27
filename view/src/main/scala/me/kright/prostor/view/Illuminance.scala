package me.kright.prostor.view

import me.kright.gametools.flatarray.FlatDoubleSerializer

/** Light that falls on a surface, lux in the linear primaries of Rec. 709. */
final case class Illuminance(r: Double, g: Double, b: Double) derives CanEqual, FlatDoubleSerializer {
  def *(times: Double): Illuminance = Illuminance(r * times, g * times, b * times)

  /** lux as a meter shows them, by which one light is brighter than another */
  def luminance: Double = Illuminance.luminance(r, g, b)
}


object Illuminance {
  /** of linear Rec. 709; of a white with r = g = b = 1 it is 1 */
  def luminance(r: Double, g: Double, b: Double): Double = 0.2126 * r + 0.7152 * g + 0.0722 * b

  /** Of a hot body: 1900 a candle, 2700 a bulb, 5800 the sun above the air, 10 000 a white star. The curve is that of Kim et al. (2002), without its
   * branch below 2222 K, which differs by 0.0005. */
  def ofKelvin(kelvin: Double, lux: Double): Illuminance = {
    require(kelvin >= 1667 && kelvin <= 25_000, s"$kelvin K: the colour of a hot body is known here from 1667 to 25000 K")

    val t = 1000 / kelvin
    val x = if (kelvin < 4000) ((-0.2661239 * t - 0.2343589) * t + 0.8776956) * t + 0.179910
      else ((-3.0258469 * t + 2.1070379) * t + 0.2226347) * t + 0.240390
    val y = if (kelvin < 4000) ((-0.9549476 * x - 1.37418593) * x + 2.09137015) * x - 0.16748867
      else ((3.0817580 * x - 5.87338670) * x + 3.75112997) * x - 0.37001483
    val (cieX, cieZ) = (x / y, (1 - x - y) / y)
    // what is redder than the red of Rec. 709 has less than no blue
    val r = Math.max(3.2404542 * cieX - 1.5371385 - 0.4985314 * cieZ, 0)
    val g = Math.max(-0.9692660 * cieX + 1.8760108 + 0.0415560 * cieZ, 0)
    val b = Math.max(0.0556434 * cieX - 0.2040259 + 1.0572252 * cieZ, 0)
    val bright = luminance(r, g, b)
    Illuminance(lux * (r / bright), lux * (g / bright), lux * (b / bright))
  }
}
