package me.kright.prostor.light.lamp

import java.util.Arrays

/** Lamps of the cells that a [[LampCube]] is cutting, from the outermost one on. */
private[light] final class LampStack {
  /** numbers of lamps */
  var lamps = new Array[Int](1 << 10)
  /** which of the 64 cells of the block that is being filled each lamp reaches, a bit for each */
  var masks = new Array[Long](1 << 10)
  /** by depth: where the lamps of each cell of the block begin, and where those of the last one end */
  private var starts = new Array[Int](4 * 65)

  def put(at: Int, lamp: Int): Unit = {
    reserve(at + 1)
    lamps(at) = lamp
  }

  def startOf(depth: Int, cell: Int): Int = starts(65 * depth + cell)

  /** puts the lamps of each cell of a block from `top` on, by the masks of those from `first` to `end`, in their order */
  def part(depth: Int, first: Int, end: Int, top: Int): Unit = {
    val row = 65 * depth
    if (row + 65 > starts.length) starts = Arrays.copyOf(starts, 2 * starts.length)
    Arrays.fill(starts, row, row + 65, 0)
    var i = first
    while (i < end) {
      var mask = masks(i)
      while (mask != 0) {
        starts(row + java.lang.Long.numberOfTrailingZeros(mask)) += 1
        mask &= mask - 1
      }
      i += 1
    }
    var sum = top
    i = 0
    while (i < 65) {
      sum += starts(row + i)
      starts(row + i) = sum
      i += 1
    }
    reserve(sum)
    // from the last one back, so each start comes down from the end of its cell
    i = end - 1
    while (i >= first) {
      var mask = masks(i)
      while (mask != 0) {
        val cell = row + java.lang.Long.numberOfTrailingZeros(mask)
        starts(cell) -= 1
        lamps(starts(cell)) = lamps(i)
        mask &= mask - 1
      }
      i -= 1
    }
  }

  private def reserve(count: Int): Unit = if (count > lamps.length) {
    val longer = Math.max(count, 2 * lamps.length)
    lamps = Arrays.copyOf(lamps, longer)
    masks = Arrays.copyOf(masks, longer)
  }
}
