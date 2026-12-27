package me.kright.prostor.light

import me.kright.gametools.mathutil.SrgbCurve

import scala.collection.mutable.ArrayBuffer

/** What blinks between frames, and does not just go on: how far a frame is from the middle of its neighbours, in green. */
final class BlinkMeter(width: Int, height: Int) {
  private val block = 8
  private val pixels = ArrayBuffer[Array[Short]]()
  private val blocks = ArrayBuffer[Array[Double]]()
  private var (jumps, strong, blinks, strongBlinks, frames) = (0L, 0L, 0L, 0L, 0L)

  /** @param rgba four bytes a pixel, as a screen shows them */
  def add(rgba: Array[Byte]): Unit = {
    val green = Array.tabulate(width * height)(i => (rgba(4 * i + 1) & 255).toShort)
    val means = new Array[Double](width / block * (height / block))
    for (y <- 0 until height; x <- 0 until width) means(y / block * (width / block) + x / block) += BlinkMeter.light(green(y * width + x)) / (block * block)
    pixels += green
    blocks += means
    if (pixels.size == 3) {
      for (i <- green.indices) {
        val twice = Math.abs(2 * pixels(1)(i) - pixels(0)(i) - pixels(2)(i))
        if (twice > 16) jumps += 1
        if (twice > 64) strong += 1
      }
      for (i <- means.indices) {
        val change = Math.abs(blocks(1)(i) - (blocks(0)(i) + blocks(2)(i)) / 2)
        if (change > 0.01) blinks += 1
        if (change > 0.03) strongBlinks += 1
      }
      pixels.remove(0)
      blocks.remove(0)
      frames += 1
    }
  }

  override def toString: String = {
    f"pixels a frame that jump by over 8 of 255: ${jumps.toDouble / frames}%.0f, over 32: ${strong.toDouble / frames}%.0f; " +
      f"blocks of 8 x 8 that blink by over 1 %% of white: ${blinks.toDouble / frames}%.2f, over 3 %%: ${strongBlinks.toDouble / frames}%.2f"
  }
}


object BlinkMeter {
  private val light = Array.tabulate(256)(value => SrgbCurve.toLinear(value / 255.0))
}
