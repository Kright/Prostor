package me.kright.prostor.stars

import me.kright.arrayview.{ArrayView2d, ArrayView2dFlat}
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.sky.MoonMap

/** Puts what was measured from place to place into the texels of a [[MoonMap]], each the mean of what fell into it. */
final class MoonGatherer(side: Int) {
  private val sums = ArrayView2dFlat[Double](side, side)
  private val counts = ArrayView2dFlat[Double](side, side)

  def add(place: Pga3dVector, value: Double): Unit = {
    val row = Math.round(MoonMap.row(place, side))
    val column = Math.round(MoonMap.column(place, side))
    if (row >= 0 && row < side && column >= 0 && column < side) {
      sums(row.toInt, column.toInt) += value
      counts(row.toInt, column.toInt) += 1
    }
  }

  /** Where nothing was measured there is the mean of the texels around, and beyond the edge of the map just 1. */
  def map(): MoonMap = {
    val places = for (row <- 0 until side; column <- 0 until side) yield (row, column)
    val filled = ArrayView2dFlat[Double](side, side)
    // nothing over nothing is no number
    for ((row, column) <- places) filled(row, column) = sums(row, column) / counts(row, column)

    val middle = (side - 1) * 0.5
    val (inside, outside) = places.partition((row, column) => Math.hypot(row - middle, column - middle) < middle + 1)
    fill(filled, inside.filter((row, column) => filled(row, column).isNaN))

    val mean = MoonGatherer.meanOfDisc(filled)
    val brightness = ArrayView2dFlat[Float](side, side)
    for ((row, column) <- inside) brightness(row, column) = (filled(row, column) / mean).toFloat
    for ((row, column) <- outside) brightness(row, column) = 1
    MoonMap(brightness)
  }

  private def fill(values: ArrayView2d[Double], holes: Seq[(Int, Int)]): Unit = {
    if (holes.isEmpty) return
    val found = for ((row, column) <- holes) yield {
      val around = for (r <- row - 1 to row + 1; c <- column - 1 to column + 1; if values.containsIndex(r, c) && !values(r, c).isNaN) yield values(r, c)
      (row, column, if (around.isEmpty) Double.NaN else around.sum / around.length)
    }
    val (left, known) = found.partition(_._3.isNaN)
    require(known.nonEmpty, "nothing was measured")
    for ((row, column, value) <- known) values(row, column) = value
    fill(values, left.map(hole => (hole._1, hole._2)))
  }
}


object MoonGatherer {
  /** Of the disc of a full moon that does not sway: it is as bright at the edge as in the middle, and a place at the edge is seen aslant. */
  def meanOfDisc(values: ArrayView2d[Double]): Double = {
    val side = values.shape0
    var sum, weights = 0.0
    val halfWidth = Math.sin(Math.toRadians(MoonMap.reach / 2))
    for (row <- 0 until side; column <- 0 until side) {
      val out = Math.hypot(row + 0.5 - side * 0.5, column + 0.5 - side * 0.5) / (side * 0.5) * halfWidth
      val aslant = 1 - 2 * out * out
      if (aslant > 0) {
        sum += aslant * values(row, column)
        weights += aslant
      }
    }
    sum / weights
  }
}
