package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.files.Sinc

/** Reads a [[DelayRing]] between its samples, by a windowed sinc of 8: DESIGN.md, 3. */
private[prostor] object SincReader {
  inline val taps = 8
  /** the newest sample it asks for is so far behind the place it reads */
  inline val ahead = 4
  /** the nearest of so many places between two samples is taken */
  private inline val phases = 2048

  private val kernels: Array[Float] = {
    val all = new Array[Float]((phases + 1) * taps)
    for (row <- 0 to phases) {
      val exact = Array.tabulate(taps)(i => Sinc.windowed(i - (ahead - 1) - row.toDouble / phases, half = ahead, cutoff = 0.9, beta = 7))
      val sum = exact.sum
      for (i <- 0 until taps) all(row * taps + i) = (exact(i) / sum).toFloat
    }
    all
  }

  /** @param from samples since the ring began: where the block before has ended
   * @param step how far each sample goes on; 1 for a tone as it is */
  def read(ring: DelayRing, from: Double, step: Double, out: Array[Float]): Unit = {
    val samples = ring.samples
    val mask = ring.size - 1
    val whole = Math.floor(from)
    val first = whole.toLong - (ahead - 1)
    val share = from - whole
    var i = 0
    while (i < out.length) {
      val at = share + i * step
      val next = at.toInt
      val kernel = ((at - next) * phases + 0.5).toInt * taps
      out(i) = around(samples, ((first + next) & mask).toInt, kernel)
      i += 1
    }
  }

  private def around(samples: Array[Float], at: Int, kernel: Int): Float =
    samples(at) * kernels(kernel) + samples(at + 1) * kernels(kernel + 1) + samples(at + 2) * kernels(kernel + 2) + samples(at + 3) * kernels(kernel + 3) +
      samples(at + 4) * kernels(kernel + 4) + samples(at + 5) * kernels(kernel + 5) + samples(at + 6) * kernels(kernel + 6) + samples(at + 7) * kernels(kernel + 7)
}
