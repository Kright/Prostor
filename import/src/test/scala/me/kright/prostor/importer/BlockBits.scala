package me.kright.prostor.importer

/** Bits of a block from the lowest of its first byte on. */
final class BlockBits(block: Array[Byte]) {
  private var position = 0

  def take(count: Int): Int = {
    var value = 0
    for (i <- 0 until count) {
      value |= (block(position >> 3) >> (position & 7) & 1) << i
      position += 1
    }
    value
  }
}
