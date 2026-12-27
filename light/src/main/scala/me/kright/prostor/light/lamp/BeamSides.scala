package me.kright.prostor.light.lamp

import java.lang.Float.{float16ToFloat, floatToFloat16, floatToRawIntBits, intBitsToFloat}

/** The window that a beam shines through, a unit ahead of the lamp: tangents from the axis to each side, negative for one past the axis. Of a beam that has
 * none all are 0.
 *
 * @param left towards +x of the lamp */
private[light] final case class BeamSides(left: Double, right: Double, bottom: Double, top: Double) derives CanEqual {
  def width: Double = left + right

  def height: Double = bottom + top

  /** @param x of its width, `y` of its height, to each side */
  def widened(x: Double, y: Double): BeamSides = BeamSides(left + width * x, right + width * x, bottom + height * y, top + height * y)

  /** a tangent, from the axis to the farthest corner */
  def corner: Double = Math.hypot(Math.max(Math.abs(left), Math.abs(right)), Math.max(Math.abs(bottom), Math.abs(top)))
}


private[light] object BeamSides {
  val none: BeamSides = BeamSides(0, 0, 0, 0)

  /** The window that the piece `candela` finds in these two numbers: the nearest to what was asked that they can hold.
   *
   * @param x 1 / the width and the share of it on the left, two half floats, as `y` of the height and of what is below */
  def ofPacked(x: Double, y: Double): BeamSides = {
    val (width, height) = (1 / scaleIn(x), 1 / scaleIn(y))
    BeamSides(shareIn(x) * width, (1 - shareIn(x)) * width, shareIn(y) * height, (1 - shareIn(y)) * height)
  }

  /** @param from radians from the axis to the first side, `to` the other one */
  def packed(from: Double, to: Double): Double = {
    for (angle <- Seq(from, to)) require(Math.abs(angle) <= 1.57, s"a side of a window $angle radians from its axis: from -1.57 to 1.57")
    require(from + to > 1e-4, s"a window of ${from + to} radians")
    val size = Math.tan(from) + Math.tan(to)
    val scale = floatToFloat16((1 / size).toFloat)
    val share = floatToFloat16((Math.tan(from) / size).toFloat)
    // it is no NaN and not under the least normal number: the first one is from 1 / 2600 to 65504
    intBitsToFloat(scale << 16 | share & 0xffff).toDouble
  }

  private def scaleIn(packed: Double): Double = float16ToFloat((floatToRawIntBits(packed.toFloat) >> 16).toShort)

  private def shareIn(packed: Double): Double = float16ToFloat(floatToRawIntBits(packed.toFloat).toShort)
}
