package me.kright.prostor.examples.islands

import me.kright.prostor.nature.Noise

import me.kright.gametools.mathutil.SrgbCurve

/** Linear, and its text is GLSL. */
final case class GroundColor(r: Double, g: Double, b: Double) {
  def mixed(other: GroundColor, share: Double): GroundColor = GroundColor(Noise.mix(r, other.r, share), Noise.mix(g, other.g, share), Noise.mix(b, other.b, share))

  def *(factor: Double): GroundColor = GroundColor(r * factor, g * factor, b * factor)

  /** as an image holds it, 0xAARRGGBB */
  def argb: Int = 0xff << 24 | code(r) << 16 | code(g) << 8 | code(b)

  override def toString: String = s"vec3($r, $g, $b)"

  private def code(light: Double): Int = Math.clamp((255 * SrgbCurve.fromLinear(light)).round, 0, 255)
}


object GroundColor {
  val meadow: GroundColor = GroundColor(0.080, 0.130, 0.030)
  val dryMeadow: GroundColor = GroundColor(0.190, 0.180, 0.055)
  val thicket: GroundColor = GroundColor(0.045, 0.085, 0.024)
  val heath: GroundColor = GroundColor(0.150, 0.110, 0.070)
  val heather: GroundColor = GroundColor(0.120, 0.075, 0.080)
  val darkRock: GroundColor = GroundColor(0.150, 0.130, 0.112)
  val rock: GroundColor = GroundColor(0.270, 0.238, 0.200)
  val sand: GroundColor = GroundColor(0.46, 0.37, 0.235)
  val lightSand: GroundColor = GroundColor(0.60, 0.50, 0.335)
}
