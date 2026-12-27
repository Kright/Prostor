package me.kright.prostor.importer

/** The least error BC5 can have on red and green, by trying end points in and just around the range of each block. */
object Bc4Search {
  private val reach = 12

  def decibels(pixels: Pixels): Double = {
    val squares = for {
      channel <- 0 until 2
      y <- 0 until pixels.height by 4
      x <- 0 until pixels.width by 4
    } yield leastSquares(Array.tabulate(16)(i => TestImages.channels(pixels(x + i % 4, y + i / 4))(channel)))
    10 * Math.log10(255.0 * 255.0 / (squares.sum / (2.0 * pixels.width * pixels.height)))
  }

  private def leastSquares(values: Array[Int]): Double = {
    val tries = for {
      high <- values.max - reach to Math.min(values.max + 1, 255)
      low <- Math.max(values.min - 1, 0) to values.min + reach
      if high > low
    } yield values.map(squareToNearest(_, low, high)).sum
    tries.minOption.getOrElse(0.0)
  }

  private def squareToNearest(value: Int, low: Int, high: Int): Double = {
    val step = (high - low) / 7.0
    val nearest = low + step * Math.clamp(Math.round((value - low) / step), 0, 7)
    (value - nearest) * (value - nearest)
  }
}
