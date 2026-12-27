package me.kright.prostor.importer

import me.kright.gametools.mathutil.{FastRange, SrgbCurvePrecomputed}

/**
 * Colours in sRGB, averaged as light and weighted by alpha.
 *
 * @param opaque the alpha of the image is ignored and becomes 1
 */
final class ColorMips(pixels: Pixels, opaque: Boolean) extends MipSource {
  private val texels = new Array[Int](pixels.width)

  // so much weight has a texel of alpha 0: where all are transparent, their plain mean is left
  private val leastWeight = 1f / 65536

  def width: Int = pixels.width

  def height: Int = pixels.height

  def read(y: Int, row: Array[Float]): Unit = {
    val srgb = ColorMips.srgb
    pixels.readRow(y, texels)
    for (x <- FastRange(width)) {
      val texel = texels(x)
      val alpha = if (opaque) 1f else Pixels.alpha(texel) / 255f
      val weight = alpha + leastWeight
      row(4 * x) = srgb.toLinear(Pixels.red(texel)) * weight
      row(4 * x + 1) = srgb.toLinear(Pixels.green(texel)) * weight
      row(4 * x + 2) = srgb.toLinear(Pixels.blue(texel)) * weight
      row(4 * x + 3) = alpha
    }
  }

  def write(means: Array[Float], levelIndex: Int, level: Pixels, y: Int): Unit = {
    val srgb = ColorMips.srgb
    for (x <- FastRange(level.width)) {
      val alpha = means(4 * x + 3)
      val perWeight = 1f / (alpha + leastWeight)
      texels(x) = Pixels.pack(
        r = srgb.fromLinear(means(4 * x) * perWeight),
        g = srgb.fromLinear(means(4 * x + 1) * perWeight),
        b = srgb.fromLinear(means(4 * x + 2) * perWeight),
        a = Pixels.toByte(alpha))
    }
    level.writeRow(y, texels)
  }
}


private object ColorMips {
  // the darkest steps of sRGB are 20 entries wide, so an entry moves the border between two bytes by 1/40 of a step
  private val srgb = new SrgbCurvePrecomputed(steps = 65535)
}
