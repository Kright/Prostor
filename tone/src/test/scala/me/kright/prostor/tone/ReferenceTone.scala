package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve

/** what `PlainTone` does, in doubles; 1 is the white of the screen */
object ReferenceTone {
  val magenta: Seq[Double] = Seq(1.0, 0.0, 1.0)

  def curve(light: Double): Double = if (light <= 0.8) light else 0.8 + 0.2 * (1 - Math.exp(-(light - 0.8) / 0.2))

  /** 0 to 1, as a screen is given them */
  def shown(color: Seq[Double]): Seq[Double] = {
    val largest = color.max
    if (!color.forall(_.isFinite)) magenta
    else color.map(light => SrgbCurve.fromLinear(Math.max(0.0, if (largest > 0) light * curve(largest) / largest else 0.0)))
  }

  def isNear(rgba: Seq[Int], color: Seq[Double]): Boolean =
    rgba(3) == 255 && shown(color).zip(rgba).forall((expected, seen) => Math.abs(seen - expected * 255) <= 1)
}
