package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.Pga3dVector

/** what `EyeTone` does, in doubles; 1 is the white of the screen */
object ReferenceEyeTone {
  /** @param knee `highlightsFrom` */
  def curve(light: Double, knee: Double = 0.6): Double = {
    val room = 1 - knee
    if (light <= knee) light else 1 - room * room / (light - knee + room)
  }

  /** the reverse of [[curve]] by default */
  def light(shown: Double): Double = if (shown <= 0.6) shown else 0.2 + 0.16 / (1 - shown)

  def luminance(color: Seq[Double]): Double = 0.2126 * color(0) + 0.7152 * color(1) + 0.0722 * color(2)

  /** Ottosson, 2020: lightness, greenish to reddish, bluish to yellowish */
  def oklab(color: Seq[Double]): Pga3dVector = {
    val l = Math.cbrt(0.4122214708 * color(0) + 0.5363325363 * color(1) + 0.0514459929 * color(2))
    val m = Math.cbrt(0.2119034982 * color(0) + 0.6806995451 * color(1) + 0.1073969566 * color(2))
    val s = Math.cbrt(0.0883024619 * color(0) + 0.2817188376 * color(1) + 0.6299787005 * color(2))
    Pga3dVector(0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s, 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
      0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s)
  }

  def ofOklab(lab: Pga3dVector): Seq[Double] = {
    def cube(x: Double): Double = x * x * x

    val l = cube(lab.x + 0.3963377774 * lab.y + 0.2158037573 * lab.z)
    val m = cube(lab.x - 0.1055613458 * lab.y - 0.0638541728 * lab.z)
    val s = cube(lab.x - 0.0894841775 * lab.y - 1.2914855480 * lab.z)
    Seq(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s, -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
      -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s)
  }

  /** what the light of a pixel, of white, is on the screen
   *
   * @param nitsOfWhite cd/m² */
  def shownLight(color: Seq[Double], nitsOfWhite: Double, knee: Double = 0.6): Seq[Double] = {
    val light = color.map(Math.max(_, 0.0))
    val seen = byRodsAndCones(light, luminance(light) * nitsOfWhite)
    val largest = seen.max
    if (largest <= knee) seen
    else {
      val left = curve(largest, knee) / largest
      val hueKept = oklab(seen.map(_ * left))
      val hueTurned = oklab(nearPrimary(seen).map(curve(_, knee)))
      ofOklab(hueTurned + (hueKept - hueTurned) * Math.sqrt(left)).map(Math.clamp(_, 0.0, 1.0))
    }
  }

  /** the light that is bent by each channel */
  def nearPrimary(color: Seq[Double]): Seq[Double] = {
    val Seq(least, middle, largest) = color.sorted: @unchecked
    val share = Math.clamp((middle / largest - 0.02) / 0.1, 0.0, 1.0)
    val isPrimary = 1 - share * share * (3 - 2 * share)
    color.map(light => if (light == largest) light else light + (least + 0.01 * largest - light) * isPrimary)
  }

  def shown(color: Seq[Double], nitsOfWhite: Double, knee: Double = 0.6): Seq[Double] =
    if (color.forall(_.isFinite)) shownLight(color, nitsOfWhite, knee).map(SrgbCurve.fromLinear) else ReferenceTone.magenta

  /** @param nits of the light the eye is used to there */
  def byRodsAndCones(color: Seq[Double], nits: Double): Seq[Double] = {
    val cones = nits / (nits + 0.16)
    val rods = 0.01 * color(0) + 0.58 * color(1) + 0.41 * color(2)
    color.zip(Seq(0.811, 1.014, 1.419)).map((light, blueGrey) => light * cones + rods * blueGrey * (1 - cones))
  }
}
