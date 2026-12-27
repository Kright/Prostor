package me.kright.prostor.light.sun

import me.kright.gametools.mathutil.FastRange

/** Some of the blocks of 64 × 64 texels of an image.
 *
 * @param side of the image in blocks, 64 at most */
private[light] final class BlockSet(val side: Int) {
  /** by row, a bit for a column */
  val rows = new Array[Long](side)

  def has(x: Int, y: Int): Boolean = (rows(y) >>> x & 1) != 0

  def add(x: Int, y: Int): Unit = rows(y) |= 1L << x

  def addAll(): Unit = java.util.Arrays.fill(rows, BlockSet.ones(side))

  def addAll(other: BlockSet): Unit = for (y <- FastRange(side)) rows(y) |= other.rows(y)

  def removeAll(other: BlockSet): Unit = for (y <- FastRange(side)) rows(y) &= ~other.rows(y)

  def clear(): Unit = java.util.Arrays.fill(rows, 0L)

  def isEmpty: Boolean = {
    for (y <- FastRange(side)) if (rows(y) != 0) return false
    true
  }

  def size: Int = {
    var sum = 0
    for (y <- FastRange(side)) sum += java.lang.Long.bitCount(rows(y))
    sum
  }
}


object BlockSet {
  /** texels of a side of a block */
  inline val texels = 64

  def ones(count: Int): Long = if (count == 64) -1L else (1L << count) - 1

  /** a row with so many blocks from `first` on, those past its end are at its beginning */
  def wrapped(first: Int, count: Int, side: Int): Long = {
    val row = ones(count)
    if (first == 0) row else ((row << first) | (row >>> (side - first))) & ones(side)
  }
}
