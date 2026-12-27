package me.kright.prostor.importer.leaves

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.Pixels

/** Rows of an image as if it had another size, no smaller than its own; texels between are linear. */
private[importer] final class StretchedPixels(pixels: Pixels, width: Int, height: Int) {
  private val same = pixels.width == width && pixels.height == height
  private val stretched = new Array[Float](width * 4)
  private val upper = new Array[Float](pixels.width * 4)
  private val lower = new Array[Float](pixels.width * 4)

  /** 4 numbers a texel, from 0 to 1; the array is the same for each row */
  def row(y: Int): Array[Float] = {
    if (same) {
      pixels.readRow(y, stretched)
    } else {
      val place = placeOf(y, height, pixels.height)
      pixels.readRow(place.toInt, upper)
      pixels.readRow(Math.min(place.toInt + 1, pixels.height - 1), lower)
      mix(downwards = place - place.toInt)
    }
    stretched
  }

  private def mix(downwards: Float): Unit =
    for (x <- FastRange(width)) {
      val place = placeOf(x, width, pixels.width)
      val left = place.toInt
      val right = Math.min(left + 1, pixels.width - 1)
      for (channel <- FastRange(4)) {
        stretched(4 * x + channel) = lerp(
          lerp(upper(4 * left + channel), upper(4 * right + channel), place - left),
          lerp(lower(4 * left + channel), lower(4 * right + channel), place - left),
          downwards)
      }
    }

  private inline def lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

  private def placeOf(i: Int, size: Int, sourceSize: Int): Float =
    Math.max((i + 0.5f) * sourceSize / size - 0.5f, 0f)
}
