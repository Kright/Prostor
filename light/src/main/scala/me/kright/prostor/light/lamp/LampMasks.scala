package me.kright.prostor.light.lamp

import java.util.Arrays

/** The lamps of each of many blocks, with the cells that each shines into, see [[LampBlock.maskOf]]. */
private[light] final class LampMasks(blocks: Int) {
  private var masks = new Array[Long](1 << 10)
  private var lamps = new Array[Int](1 << 10)
  /** the next one of the same block, -1 for none */
  private var next = new Array[Int](1 << 10)
  private val first = new Array[Int](blocks)
  private var size = 0

  def clear(): Unit = {
    size = 0
    Arrays.fill(first, -1)
  }

  def isEmpty(block: Int): Boolean = first(block) < 0

  def add(block: Int, lamp: Int, mask: Long): Unit = if (mask != 0) {
    if (size == masks.length) {
      masks = Arrays.copyOf(masks, 2 * size)
      lamps = Arrays.copyOf(lamps, 2 * size)
      next = Arrays.copyOf(next, 2 * size)
    }
    masks(size) = mask
    lamps(size) = lamp
    next(size) = first(block)
    first(block) = size
    size += 1
  }

  /** @param body takes a lamp and one of its cells: from the lamp that was added last */
  inline def foreach(block: Int)(inline body: (Int, Int) => Unit): Unit = {
    var i = first(block)
    while (i >= 0) {
      val lamp = lamps(i)
      var mask = masks(i)
      while (mask != 0) {
        body(lamp, java.lang.Long.numberOfTrailingZeros(mask))
        mask &= mask - 1
      }
      i = next(i)
    }
  }
}
