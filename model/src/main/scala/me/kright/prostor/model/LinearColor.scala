package me.kright.prostor.model

import me.kright.gametools.mathutil.SrgbCurve

/** Linear light with the primaries of Rec. 709, not the numbers of sRGB. */
final case class LinearColor(r: Double, g: Double, b: Double) derives CanEqual

object LinearColor {
  val black: LinearColor = LinearColor(0, 0, 0)
  val white: LinearColor = LinearColor(1, 1, 1)

  /** The numbers of a picker of colours, from 0 to 1: `#ff8000` is `ofSrgb(1, 0.5, 0)`. */
  def ofSrgb(r: Double, g: Double, b: Double): LinearColor = LinearColor(SrgbCurve.toLinear(r), SrgbCurve.toLinear(g), SrgbCurve.toLinear(b))
}
