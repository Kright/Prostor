package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange

import java.util.Arrays

/** Writes the rows of one level as they come and hands their halves to the next one. */
private final class MipLevelWriter(source: MipSource, levelIndex: Int, level: Pixels, next: MipLevelWriter | Null) {
  private val columns = HalvingWeights(level.width)
  private val rows = HalvingWeights(level.height)
  private val columnWeights = Array.tabulate(columns.half * columns.taps)(k => columns(k / columns.taps, k % columns.taps))
  private val halfRow = new Array[Float](columns.half * 4)
  private val sum = new Array[Float](columns.half * 4)

  def take(y: Int, row: Array[Float]): Unit = {
    source.write(row, levelIndex, level, y)
    if (next != null) {
      halveColumns(row)
      val i = y / 2
      if (rows.taps == 3 && y % 2 == 0 && i > 0) {
        addTo(i - 1, tap = 2)
      }
      if (i < rows.half) {
        addTo(i, tap = y % 2)
      }
    }
  }

  private def addTo(i: Int, tap: Int): Unit = {
    val weight = rows(i, tap)
    for (k <- FastRange(sum.length)) sum(k) += halfRow(k) * weight
    if (tap == rows.taps - 1) {
      next.nn.take(i, sum)
      Arrays.fill(sum, 0f)
    }
  }

  private def halveColumns(row: Array[Float]): Unit =
    columns.taps match {
      case 1 => System.arraycopy(row, 0, halfRow, 0, 4)
      case 2 =>
        for (i <- FastRange(columns.half)) {
          val to = i * 4
          val from = i * 8
          halfRow(to) = (row(from) + row(from + 4)) * 0.5f
          halfRow(to + 1) = (row(from + 1) + row(from + 5)) * 0.5f
          halfRow(to + 2) = (row(from + 2) + row(from + 6)) * 0.5f
          halfRow(to + 3) = (row(from + 3) + row(from + 7)) * 0.5f
        }
      case _ =>
        for (i <- FastRange(columns.half); channel <- FastRange(4)) {
          val from = i * 8 + channel
          halfRow(i * 4 + channel) =
            row(from) * columnWeights(3 * i) + row(from + 4) * columnWeights(3 * i + 1) + row(from + 8) * columnWeights(3 * i + 2)
        }
    }
}
