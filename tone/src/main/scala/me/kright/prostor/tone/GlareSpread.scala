package me.kright.prostor.tone

import me.kright.prostor.view.{EyeField, Viewpoint}

import scala.collection.immutable.ArraySeq

/** How the displays of a viewpoint lie on the levels of a [[Glare]] and what part of the light each level spreads. */
private[tone] final class GlareSpread(viewpoint: Viewpoint, levels: GlareLevels, val eye: EyeGlare) {
  val field: EyeField = new EyeField(viewpoint)
  private val finest = levels.images(0).info

  val middleX: Float = field.middleX.toFloat
  val middleY: Float = field.middleY.toFloat

  /** the angle of a texel of the finest level: two pixels, so that no pixel is left out, or more for displays far from each other */
  val texel: Double = ArraySeq(2 * viewpoint.pixelAngle, field.width / Math.max(finest.width - 2, 1), field.height / Math.max(finest.height - 2, 1)).max

  /** Of the light a screen cannot show, what goes into each level. A level is close to a Gaussian, two thirds of which are within √2 of its
   * deviation; it stands for the angles around that one. An array, for an `ArraySeq` makes an object of each number that is read in a frame. */
  val shares: Array[Double] = {
    val radii = ArraySeq.tabulate(levels.images.length)(i => Math.sqrt(2 * GlareSpread.variance(i)) * texel)
    val bounds = viewpoint.pixelAngle / 2 +: radii.zip(radii.drop(1)).map((radius, next) => Math.sqrt(radius * next)) :+ radii.last * Math.sqrt(2)
    val within = bounds.map(eye.shareWithin)
    Array.tabulate(radii.length)(i => within(i + 1) - within(i))
  }

  /** the rest stays in its pixel */
  val moved: Double = shares.sum
}


private object GlareSpread {
  /** of a point of light on the way down to a level and back, in squared texels of the finest one: 3 texels of its own by each step, and a
   * third by the tents of the first and the last */
  def variance(level: Int): Double = Math.pow(4, level) - 1 + 1.0 / 3
}
