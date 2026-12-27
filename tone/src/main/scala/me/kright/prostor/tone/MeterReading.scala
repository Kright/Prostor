package me.kright.prostor.tone

/** What the counts of `meter.comp` tell: `bins` of a histogram of brightness, and behind them three sums of colour. What they do not tell stays as it was. */
private[tone] final class MeterReading {
  /** cd/m², the mean without the darkest and the brightest tenth; 0 before there is any */
  var nits: Double = 0.0

  /** stops from the end of the darkest tenth to the beginning of the brightest */
  var spread: Double = Double.PositiveInfinity

  private val lastColor = new LightColor
  private var hasColor = false

  def color: LightColor | Null = if (hasColor) lastColor else null

  def forget(): Unit = {
    nits = 0
    spread = Double.PositiveInfinity
    hasColor = false
  }

  /** @param brightBias of the [[Meter]] */
  def take(counts: Array[Int], brightBias: Double): Unit = {
    val total = MeterReading.total(counts)
    if (total == 0) return

    nits = MeterReading.nitsOf(counts, total, brightBias)
    spread = (MeterReading.binAt(counts, total * (1 - MeterReading.cut)) - MeterReading.binAt(counts, total * MeterReading.cut)) / MeterReading.perStop
    takeColor(counts, total)
  }

  private def takeColor(counts: Array[Int], total: Double): Unit = {
    val ofLight = counts(MeterReading.bins).toDouble
    if (ofLight < MeterReading.leastOfColor * total) return

    lastColor.set(
      longs = MeterReading.longsCounted * (counts(MeterReading.bins + 1) / ofLight - 0.5),
      shorts = MeterReading.shortsCounted * (counts(MeterReading.bins + 2) / ofLight - 0.5))
    hasColor = true
  }
}


private[tone] object MeterReading {
  /** the bins; how much is of a colour that light has; that times the places of its `longs` and `shorts` between the ends, 0 to 1 */
  inline val numbers = 1024
  /** up to 2e9 cd/m², over the disc of the sun */
  inline val bins = 1020
  /** the binary logarithm of cd/m² of the first bin: a hundredth of the sky of a moonless night */
  inline val first = -20f
  inline val perStop = 20f
  /** from the least to the greatest of what is counted of `longs` and `shorts`, 0 in the middle */
  inline val longsCounted = 4.0
  inline val shortsCounted = 16.0

  private inline val cut = 0.1
  /** of the view: less than that tells no colour */
  private inline val leastOfColor = 0.03

  private def total(counts: Array[Int]): Double = {
    var sum = 0.0
    var i = 0
    while (i < bins) {
      sum += counts(i)
      i += 1
    }
    sum
  }

  private def nitsOf(counts: Array[Int], total: Double, brightBias: Double): Double = {
    val ofLogarithm = meanOf(counts, total)(bin => bin)
    val perBin = brightBias * Math.log(2) / perStop
    // a power relative to that mean, so that neither the bright overflow nor a small one is lost in 1
    val above = if (perBin == 0) 0.0 else Math.log1p(meanOf(counts, total)(bin => Math.expm1(perBin * (bin - ofLogarithm)))) / perBin
    Math.pow(2, first + (ofLogarithm + above) / perStop)
  }

  /** over what is between the darkest and the brightest tenth */
  private inline def meanOf(counts: Array[Int], total: Double)(inline ofBin: Int => Double): Double = {
    var below = 0.0
    var sum = 0.0
    var i = 0
    while (i < bins) {
      val taken = Math.min(below + counts(i), total * (1 - cut)) - Math.max(below, total * cut)
      if (taken > 0) sum += taken * ofBin(i)
      below += counts(i)
      i += 1
    }
    sum / (total * (1 - 2 * cut))
  }

  /** with a fraction: below which place there is so much */
  private def binAt(counts: Array[Int], amount: Double): Double = {
    var below = 0.0
    var i = 0
    while (i < bins - 1 && below + counts(i) < amount) {
      below += counts(i)
      i += 1
    }
    i + (amount - below) / Math.max(counts(i), 1)
  }
}
