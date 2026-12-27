package me.kright.prostor.light.sun

import me.kright.gametools.mathutil.FastRange

/** Rectangles of blocks of an image that is a torus. None goes over the side of the image or over the seam, so each is a rectangle in the
 * world too. */
private[light] final class BlockRectangles(side: Int) {
  private var numbers = new Array[Int](16 * 4)
  private var count = 0
  private val left = new BlockSet(side)

  def size: Int = count

  def x(i: Int): Int = numbers(4 * i)

  def y(i: Int): Int = numbers(4 * i + 1)

  def width(i: Int): Int = numbers(4 * i + 2)

  def height(i: Int): Int = numbers(4 * i + 3)

  def clear(): Unit = count = 0

  /** Those that hold all of `blocks` in rows before `rowsEnd`: exactly, or with others around them if there would be more than `most`.
   *
   * @param seamX the column where the farthest blocks meet
   * @param seamY and the row */
  def cover(blocks: BlockSet, seamX: Int, seamY: Int, most: Int, rowsEnd: Int = side): Unit = {
    clear()
    left.clear()
    left.addAll(blocks)
    eachPart(seamX, seamY, rowsEnd)(coverPart)
    if (count > most) {
      clear()
      left.addAll(blocks)
      eachPart(seamX, seamY, rowsEnd)(boundPart)
    }
  }

  private inline def eachPart(seamX: Int, seamY: Int, rowsEnd: Int)(inline body: (Long, Int, Int) => Unit): Unit = {
    val before = BlockSet.ones(seamX)
    val after = BlockSet.ones(side) & ~before
    body(before, 0, Math.min(seamY, rowsEnd))
    body(after, 0, Math.min(seamY, rowsEnd))
    body(before, seamY, rowsEnd)
    body(after, seamY, rowsEnd)
  }

  private def coverPart(columns: Long, fromY: Int, endY: Int): Unit = {
    FastRange.cfor(fromY, _ < endY, _ + 1) { y =>
      while ((left.rows(y) & columns) != 0) {
        val row = left.rows(y) & columns
        val x = java.lang.Long.numberOfTrailingZeros(row)
        val width = java.lang.Long.numberOfTrailingZeros(~(row >>> x))
        val taken = BlockSet.ones(width) << x
        var end = y
        while (end < endY && (left.rows(end) & taken) == taken) {
          left.rows(end) &= ~taken
          end += 1
        }
        add(x, y, width, end - y)
      }
    }
  }

  private def boundPart(columns: Long, fromY: Int, endY: Int): Unit = {
    var all = 0L
    var first = -1
    var last = -1
    FastRange.cfor(fromY, _ < endY, _ + 1) { y =>
      val row = left.rows(y) & columns
      if (row != 0) {
        all |= row
        if (first < 0) first = y
        last = y
      }
    }
    if (first >= 0) {
      val x = java.lang.Long.numberOfTrailingZeros(all)
      add(x, first, 64 - java.lang.Long.numberOfLeadingZeros(all) - x, last + 1 - first)
    }
  }

  private def add(x: Int, y: Int, width: Int, height: Int): Unit = {
    if (4 * count == numbers.length) numbers = java.util.Arrays.copyOf(numbers, 2 * numbers.length)
    numbers(4 * count) = x
    numbers(4 * count + 1) = y
    numbers(4 * count + 2) = width
    numbers(4 * count + 3) = height
    count += 1
  }
}
