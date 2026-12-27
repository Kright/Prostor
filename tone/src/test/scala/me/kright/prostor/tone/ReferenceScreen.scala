package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.prostor.vulkan.VulkanSignal

/** what a screen makes of a signal, in doubles, by the documents that define it */
object ReferenceScreen {
  /** cd/m² of a code from 0 to 1: the EOTF of SMPTE ST 2084 */
  def nitsOfPq(code: Double): Double = {
    val power = Math.pow(code, 1 / 78.84375)
    10_000 * Math.pow(Math.max(power - 0.8359375, 0) / (18.8515625 - 18.6875 * power), 1 / 0.1593017578125)
  }

  /** the light of Rec. 2020 in the primaries of Rec. 709 (ITU-R BT.2407, annex 1) */
  def narrow(wide: Seq[Double]): Seq[Double] = Seq(
    1.660491 * wide(0) - 0.587641 * wide(1) - 0.072850 * wide(2),
    -0.124550 * wide(0) + 1.132900 * wide(1) - 0.008349 * wide(2),
    -0.018151 * wide(0) - 0.100579 * wide(1) + 1.118730 * wide(2))

  /** cd/m² in the primaries of sRGB */
  def nits(screen: Screen, sent: Seq[Double]): Seq[Double] = screen.signal match {
    case VulkanSignal.Srgb8 | VulkanSignal.Srgb10 => sent.map(SrgbCurve.toLinear(_) * screen.peak)
    case VulkanSignal.Hdr10 => narrow(sent.map(nitsOfPq))
    case VulkanSignal.ScRgb => sent.map(_ * 80)
  }

  /** what a player corrects, of a light that is 1 for white paper */
  def corrected(screen: Screen, light: Seq[Double]): Seq[Double] = {
    val grey = ReferenceEyeTone.luminance(light)
    val balanced = light.map(it => grey + screen.saturation * (it - grey)).zip(Seq(screen.red, screen.green, screen.blue)).map(_ * _)
    if (screen.gamma == 1 && screen.black == 0) balanced
    else balanced.map { light =>
      val still = Math.min(screen.headroom, 1)
      val code = SrgbCurve.fromLinear(light / still)
      val bent = if (code < 1) Math.pow(code, 1 / screen.gamma) else code
      still * SrgbCurve.toLinear(bent + SrgbCurve.fromLinear(screen.black / screen.white / still) * Math.pow(1 - Math.min(bent, 1), 4))
    }
  }

  /** cd/m² that `EyeTone` gives a colour, 1 being white paper
   *
   * @param nitsOfWhite cd/m² of the world */
  def shownNits(screen: Screen, color: Seq[Double], nitsOfWhite: Double): Seq[Double] = {
    val ofPeak = ReferenceEyeTone.shownLight(color.map(_ / screen.headroom), nitsOfWhite * screen.headroom)
    corrected(screen, ofPeak.map(_ * screen.headroom)).map(_ * screen.white)
  }
}
