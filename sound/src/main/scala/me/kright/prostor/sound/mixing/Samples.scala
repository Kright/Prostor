package me.kright.prostor.sound.mixing

private[prostor] object Samples {
  /** What a filter remembers of a sound that has died away, or 0 once that is under −500 dB. It would halve for ever, and numbers too small for their usual form are a hundred times slower on some processors:
   * everything that feeds back passes through here, once a block at least. */
  def orSilence(trace: Double): Double = if (Math.abs(trace) < 1e-25) 0 else trace
  def orSilence(trace: Float): Float = if (Math.abs(trace) < 1e-25f) 0 else trace

  /** what a game has set: nan, or less than 0, is silence and spoils nothing */
  def gain(told: Double): Double = if (told > 0 && told < Double.PositiveInfinity) told else 0

  def areFinite(samples: Array[Float]): Boolean = {
    // 0 as long as all are numbers, and nan for ever after
    var sum = 0f
    var i = 0
    while (i < samples.length) {
      sum += samples(i) * 0f
      i += 1
    }
    sum == 0f
  }

  /** each by what lies evenly between `from`, which the sample before had, and `to`, which the last one has */
  def multiply(samples: Array[Float], from: Double, to: Double): Unit = {
    val step = ((to - from) / samples.length).toFloat
    val first = from.toFloat + step
    var i = 0
    while (i < samples.length) {
      samples(i) *= first + step * i
      i += 1
    }
  }

  /** the same, and the result is added to `sum` */
  def addTo(sum: Array[Float], samples: Array[Float], from: Double, to: Double): Unit = {
    val step = ((to - from) / samples.length).toFloat
    val first = from.toFloat + step
    var i = 0
    while (i < samples.length) {
      sum(i) += samples(i) * (first + step * i)
      i += 1
    }
  }

  def peak(samples: Array[Float]): Float = {
    var most = 0f
    var i = 0
    while (i < samples.length) {
      most = Math.max(most, Math.abs(samples(i)))
      i += 1
    }
    most
  }
}
