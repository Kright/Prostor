package me.kright.prostor.light

/** The maps of the sun: squares around the viewpoint, each `ratio` times as wide as the one before.
 *
 * @param side    of each, texels
 * @param nearest a half of the width of the first, metres
 * @param ratio   20, 100 and 500 m are three levels from 20 by 5
 * @param band    of a level, what it has at its edge of the next one, 0 for a line
 * @param leastLux a weaker light casts none, and no pixel asks: 1 is for a night without shadows of the moon, which gives 0.3. The maps stay for a stronger one */
final case class SunShadows(side: Int = 2048, levels: Int = 7, nearest: Double = 12, ratio: Double = 3,
                            band: Double = 0.1, filter: ShadowFilter = ShadowFilter.Tent7, bias: ShadowBias = ShadowBias(), leastLux: Double = 0) {
  require(side >= 512 && side <= 4096 && Integer.bitCount(side) == 1, s"maps of the sun of $side texels: a power of two from 512 to 4096")
  require(levels >= 1 && levels <= 8, s"$levels levels of the shadow of the sun: from 1 to 8")
  require(nearest > 0 && nearest < 1000, s"the first level of the shadow of the sun reaches $nearest m: from 0 to 1000")
  require(ratio >= 1.25 && ratio <= 10, s"levels of the shadow of the sun $ratio times as wide each: from 1.25 to 10")
  require(band >= 0 && band <= 0.5, s"levels of the shadow of the sun with $band of them mixed with the next: from 0 to 0.5")
  require(leastLux >= 0, s"no light of the sky weaker than $leastLux lux casts shadows: from 0")

  private[light] def hasMapsOf(other: SunShadows): Boolean = copy(band = other.band, filter = other.filter, bias = other.bias, leastLux = other.leastLux) == other

  /** metres */
  def texelOf(level: Int): Double = 2 * nearest * Math.pow(ratio, level) / side
}


object SunShadows {
  /** where there may be none too */
  given CanEqual[SunShadows | Null, SunShadows | Null] = CanEqual.derived
}
