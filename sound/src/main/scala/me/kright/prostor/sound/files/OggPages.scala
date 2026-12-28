package me.kright.prostor.sound.files

/** Pages of OGG, each with a sum of its bytes. They are compared before stb sees them, for one changed byte may make it read outside of its memory, and that ends the program. */
private[files] object OggPages {
  private inline val header = 27
  private inline val sumAt = 22
  private inline val countAt = 26

  private val sums = Array.tabulate(256) { byte =>
    (0 until 8).foldLeft(byte << 24)((sum, _) => (sum << 1) ^ (if (sum < 0) 0x04c11db7 else 0))
  }

  /** how many there are up to the end of the last whole page: a file that was cut short loses the rest
   *
   * @throws IllegalArgumentException if a page is not as it was written */
  def wholeBytes(bytes: Array[Byte], name: String): Int = {
    var at = 0
    while (at + header <= bytes.length) {
      val count = bytes(at + countAt) & 0xff
      val isOgg = bytes(at) == 'O' && bytes(at + 1) == 'g' && bytes(at + 2) == 'g' && bytes(at + 3) == 'S'
      if (!isOgg) throw new IllegalArgumentException(s"$name is damaged: no page of OGG at byte $at")
      if (at + header + count > bytes.length) return at
      var end = at + header + count
      for (i <- 0 until count) end += bytes(at + header + i) & 0xff
      if (end > bytes.length) return at
      if (sumOf(bytes, at, end) != told(bytes, at + sumAt)) throw new IllegalArgumentException(s"$name is damaged: the page of OGG at byte $at has another sum than is written in it")
      at = end
    }
    at
  }

  private def told(bytes: Array[Byte], at: Int): Int =
    (bytes(at) & 0xff) | (bytes(at + 1) & 0xff) << 8 | (bytes(at + 2) & 0xff) << 16 | bytes(at + 3) << 24

  /** as if the sum itself were 0 */
  private def sumOf(bytes: Array[Byte], from: Int, until: Int): Int = {
    var sum = 0
    var i = from
    while (i < until) {
      val byte = if (i >= from + sumAt && i < from + sumAt + 4) 0 else bytes(i) & 0xff
      sum = (sum << 8) ^ sums((sum >>> 24) ^ byte)
      i += 1
    }
    sum
  }
}
