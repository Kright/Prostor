package me.kright.prostor.model

import me.kright.gametools.mathutil.{MathUtil, SrgbCurve}

/** Linear light with the primaries of Rec. 709, not the numbers of sRGB. */
final case class LinearColor(r: Double, g: Double, b: Double) derives CanEqual {
  def *(light: Double): LinearColor = LinearColor(r * light, g * light, b * light)
}

object LinearColor {
  val black: LinearColor = LinearColor(0, 0, 0)
  val white: LinearColor = LinearColor(1, 1, 1)

  /** The numbers of a picker of colours, from 0 to 1: `#ff8000` is `ofSrgb(1, 0.5, 0)`. */
  def ofSrgb(r: Double, g: Double, b: Double): LinearColor = LinearColor(SrgbCurve.toLinear(r), SrgbCurve.toLinear(g), SrgbCurve.toLinear(b))

  def interpolate(a: LinearColor, b: LinearColor, share: Double): LinearColor =
    LinearColor(MathUtil.interpolate(a.r, b.r, share), MathUtil.interpolate(a.g, b.g, share), MathUtil.interpolate(a.b, b.b, share))
}
