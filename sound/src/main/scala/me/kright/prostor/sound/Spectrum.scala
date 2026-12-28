package me.kright.prostor.sound

import java.awt.image.BufferedImage

/** Which tones are in samples. */
private[sound] object Spectrum {
  private inline val size = 4096
  /** between the middles of windows that lie over each other */
  private inline val step = size / 4
  /** of Gauss: the logarithm of a peak under it is a parabola, so three points tell where its top is */
  private val window = Array.tabulate(size)(i => Math.exp(-0.5 * Math.pow((i - size / 2) / (size / 8.0), 2)))

  /** hertz */
  def strongest(samples: Array[Float], centre: Int): Double = {
    val powers = powersAt(samples, centre)
    val top = (2 until size / 2 - 1).maxBy(powers(_))
    val (below, here, above) = (Math.log(powers(top - 1)), Math.log(powers(top)), Math.log(powers(top + 1)))
    (top + 0.5 * (below - above) / (below - 2 * here + above)) * SoundBlock.rate / size
  }

  /** of what lies between two frequencies, over the samples from `first` to `end` */
  def meanSquare(samples: Array[Float], first: Int, end: Int, low: Double, high: Double): Double = {
    val bins = Math.ceil(low * size / SoundBlock.rate).toInt until Math.min(size / 2, Math.ceil(high * size / SoundBlock.rate).toInt)
    val centres = first + step / 2 until Math.max(end, first + step / 2 + 1) by step
    val sum = centres.iterator.map { centre =>
      val powers = powersAt(samples, centre)
      bins.map(powers(_)).sum
    }.sum
    2 * sum / (centres.size * size * window.map(it => it * it).sum)
  }

  /** all that is not within 60 Hz of the strongest, against it */
  def falseDb(samples: Array[Float], centre: Int): Double = {
    val powers = powersAt(samples, centre)
    val top = powers.indices.maxBy(powers(_))
    val beside = 60 * size / SoundBlock.rate + 1
    10 * Math.log10(powers.indices.filter(i => i > 2 && Math.abs(i - top) > beside).map(powers(_)).max / powers(top))
  }

  def picture(samples: Array[Float], height: Int): BufferedImage = {
    val width = Math.max(1, samples.length / SoundBlock.frames)
    val image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    // what a tone that fills the output has at its peak
    val full = Math.pow(window.sum / 2, 2)
    for (x <- 0 until width) {
      val powers = powersAt(samples, x * SoundBlock.frames)
      for (y <- 0 until height) {
        def bin(row: Double): Int = Math.min(size / 2 - 1, (30 * Math.pow(20_000.0 / 30, row / height) * size / SoundBlock.rate).toInt)

        val power = (bin(y) to bin(y + 1)).map(powers(_)).max / full
        image.setRGB(x, height - 1 - y, color(1 + 10 * Math.log10(power + 1e-12) / 100))
      }
    }
    image
  }

  /** black, blue, red, yellow, white */
  private def color(share: Double): Int = {
    val at = 4 * Math.min(1.0, Math.max(0.0, share))
    def part(from: Double): Int = (255 * Math.min(1.0, Math.max(0.0, at - from))).toInt

    val blue = if (at < 1) part(0) else if (at < 2) (255 * (2 - at)).toInt else part(3)
    part(1) << 16 | part(2) << 8 | blue
  }

  private def powersAt(samples: Array[Float], centre: Int): Array[Double] = {
    val real = new Array[Double](size)
    val imaginary = new Array[Double](size)
    for (i <- 0 until size) {
      val at = centre - size / 2 + i
      if (at >= 0 && at < samples.length) real(i) = samples(at) * window(i)
    }
    transform(real, imaginary)
    Array.tabulate(size / 2)(i => real(i) * real(i) + imaginary(i) * imaginary(i) + 1e-30)
  }

  /** of Fourier, in place */
  private def transform(real: Array[Double], imaginary: Array[Double]): Unit = {
    val bits = Integer.numberOfTrailingZeros(size)
    for (i <- 0 until size) {
      val other = Integer.reverse(i) >>> (32 - bits)
      if (other > i) {
        val kept = real(i)
        real(i) = real(other)
        real(other) = kept
      }
    }
    var half = 1
    while (half < size) {
      for (k <- 0 until half) {
        val angle = -Math.PI * k / half
        val cos = Math.cos(angle)
        val sin = Math.sin(angle)
        var i = k
        while (i < size) {
          val j = i + half
          val re = real(j) * cos - imaginary(j) * sin
          val im = real(j) * sin + imaginary(j) * cos
          real(j) = real(i) - re
          imaginary(j) = imaginary(i) - im
          real(i) += re
          imaginary(i) += im
          i += 2 * half
        }
      }
      half *= 2
    }
  }
}
