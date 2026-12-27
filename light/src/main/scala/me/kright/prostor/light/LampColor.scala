package me.kright.prostor.light

import me.kright.prostor.view.Illuminance

/** What a candela of a lamp is in the linear primaries of Rec. 709. Its luminance is 1, so candela stay what a meter shows; hence a pure
 * red is (4.7, 0, 0). */
final case class LampColor(r: Double, g: Double, b: Double) derives CanEqual {
  if (!(r >= 0 && g >= 0 && b >= 0 && Math.abs(Illuminance.luminance(r, g, b) - 1) < 1e-3)) {
    throw new IllegalArgumentException(s"$this has a luminance of ${Illuminance.luminance(r, g, b)}, not 1: LampColor.like makes one of any colour")
  }
}


object LampColor {
  val white: LampColor = LampColor(1, 1, 1)

  /** @param r linear, as `g` and `b`; how bright they are does not matter */
  def like(r: Double, g: Double, b: Double): LampColor = {
    val bright = Illuminance.luminance(r, g, b)
    require(bright > 0 && bright < Double.PositiveInfinity, s"a lamp has a colour, and ($r, $g, $b) has none")
    LampColor(r / bright, g / bright, b / bright)
  }

  /** of a hot body: 1900 a candle, 2000 sodium, 2700 a bulb, 4000 to 6500 white LEDs */
  def ofKelvin(kelvin: Double): LampColor = {
    val light = Illuminance.ofKelvin(kelvin, lux = 1)
    LampColor(light.r, light.g, light.b)
  }
}
