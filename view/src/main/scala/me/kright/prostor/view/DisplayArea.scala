package me.kright.prostor.view

import scala.collection.immutable.ArraySeq

/** The pixels of a window in the picture of several, or of one display of several in a window; from the top left corner. */
final case class DisplayArea(x: Int, y: Int, width: Int, height: Int) derives CanEqual {
  def aspect: Double = width.toDouble / height

  def isEmpty: Boolean = width <= 0 || height <= 0

  /** the pixels of a picture `factor` times as large; areas that touch still do */
  def scaled(factor: Double): DisplayArea = {
    val left = Math.round(x * factor).toInt
    val top = Math.round(y * factor).toInt
    DisplayArea(left, top, Math.max(Math.round((x + width) * factor).toInt - left, 1), Math.max(Math.round((y + height) * factor).toInt - top, 1))
  }

  def moved(right: Int, down: Int): DisplayArea = copy(x = x + right, y = y + down)

  /** side by side, as equal as whole pixels let them be
   *
   * @param hidden pixels between two of them, half of all at most */
  def columns(count: Int, hidden: Int = 0): ArraySeq[DisplayArea] = {
    val between = if (count == 1) 0 else Math.min(hidden, width / 2 / (count - 1))
    val seen = width - between * (count - 1)
    ArraySeq.tabulate(count) { i =>
      val left = seen * i / count
      DisplayArea(x + left + between * i, y, seen * (i + 1) / count - left, height)
    }
  }
}


object DisplayArea {
  /** of windows from left to right, each beside the one before */
  def row(sizes: ArraySeq[(Int, Int)]): ArraySeq[DisplayArea] = {
    val lefts = sizes.scanLeft(0)((x, size) => x + size._1)
    ArraySeq.tabulate(sizes.size)(i => DisplayArea(lefts(i), y = 0, sizes(i)._1, sizes(i)._2))
  }
}
