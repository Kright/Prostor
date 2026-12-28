package me.kright.prostor.examples.drift

import me.kright.prostor.sound.SoundBlock

/** What an ear gets of an engine of two firings in a turn: by the curve A, for low tones are heard less. */
object EngineHearing {
  /** of the curve A at 48 kHz */
  private val ahead = Array(0.234301792299513, -0.468603584599025, -0.234301792299513, 0.937207169198055, -0.234301792299515, -0.468603584599025, 0.234301792299513)
  private val back = Array(1, -4.113043408775872, 6.553121752655049, -4.990849294163383, 1.785737302937575, -0.246190595319488, 0.011224250033231)

  def weighted(samples: Array[Float]): Array[Double] = {
    val heard = new Array[Double](samples.length)
    for (i <- back.length until samples.length) heard(i) = ahead.indices.map(k => ahead(k) * samples(i - k)).sum - (1 until back.length).map(k => back(k) * heard(i - k)).sum
    heard
  }

  /** the mean over the last second, in decibels under the full output */
  def levelDb(samples: Array[Float]): Double = 10 * Math.log10(weighted(samples).takeRight(SoundBlock.rate).map(it => it * it).sum / SoundBlock.rate)

  /** How like what follows a firing is to what followed the one before, the middle of all windows of 80 ms: 1 for an organ, 0 for a noise or for firings that come unevenly. */
  def periodicity(samples: Array[Float], turns: Double): Double = {
    val heard = weighted(samples)
    val (window, lag) = (SoundBlock.rate * 80 / 1000, SoundBlock.rate * 30 / turns)
    val likeness = for (from <- SoundBlock.rate / 2 until heard.length - 2 * window by window / 2) yield {
      // a firing seldom comes after a whole number of samples
      Seq(lag.floor.toInt, lag.ceil.toInt).map { late =>
        val (a, b) = (heard.slice(from, from + window), heard.slice(from + late, from + late + window))
        a.indices.map(i => a(i) * b(i)).sum / Math.sqrt(a.map(it => it * it).sum * b.map(it => it * it).sum)
      }.max
    }
    likeness.sorted.apply(likeness.size / 2)
  }
}
