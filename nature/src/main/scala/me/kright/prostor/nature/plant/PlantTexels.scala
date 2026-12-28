package me.kright.prostor.nature.plant

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.Noise

/** 0xRRGGBB of what the pictures of a plant hold */
private[nature] object PlantTexels {
  def srgb(r: Double, g: Double, b: Double): Int = byte(SrgbCurve.fromLinear(r)) << 16 | byte(SrgbCurve.fromLinear(g)) << 8 | byte(SrgbCurve.fromLinear(b))

  /** of a normal whose z is towards the eye */
  def normal(x: Double, y: Double): Int = byte(0.5 + 0.5 * x) << 16 | byte(0.5 + 0.5 * y) << 8 | 0xff

  def srgb(color: LinearColor): Int = srgb(color.r, color.g, color.b)

  /** the normal of what leans so much, any numbers: to the right, and up */
  def lean(x: Double, y: Double): Int = {
    val share = 1 / Math.sqrt(1 + x * x + y * y)
    normal(x * share, y * share)
  }

  def tinted(color: LinearColor, light: Double, yellow: Double): LinearColor =
    LinearColor(color.r * light * (1 + yellow), color.g * light * (1 + 0.35 * yellow), color.b * light)

  def mean(a: LinearColor, b: LinearColor, share: Double): LinearColor =
    LinearColor(Noise.mix(a.r, b.r, share), Noise.mix(a.g, b.g, share), Noise.mix(a.b, b.b, share))

  private def byte(share: Double): Int = Math.clamp((255 * share).round, 0, 255)
}
