package me.kright.prostor.tone

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class MeterReadingSuite extends AnyFunSuite {
  private def read(brightBias: Double, counts: (Int, Int)*): Double = {
    val all = new Array[Int](MeterReading.numbers)
    for ((bin, count) <- counts) all(bin) = count
    val reading = new MeterReading
    reading.take(all, brightBias)
    reading.nits
  }

  private def nitsOf(bin: Double): Double = Math.pow(2, MeterReading.first + bin / MeterReading.perStop)

  private def isNear(nits: Double, expected: Double): Boolean = Math.abs(nits / expected - 1) < 1e-9

  test("one brightness reads the same by any power") {
    for (brightBias <- Seq(0.0, 1e-300, 1e-9, 0.5, 1.0); bin <- Seq(0, 500, MeterReading.bins - 1)) assert(isNear(read(brightBias, bin -> 1000), nitsOf(bin)))
  }

  test("two brightnesses read as the formula says over what is left without the tenths, from one end of the bins to the other") {
    for ((dark, bright) <- Seq((400, 540), (0, MeterReading.bins - 1)); share <- Seq(0.5, 0.3); brightBias <- Seq(0.01, 0.5, 1.0)) {
      val ofBright = (share - 0.1) / 0.8
      val expected = Math.pow((1 - ofBright) * Math.pow(nitsOf(dark), brightBias) + ofBright * Math.pow(nitsOf(bright), brightBias), 1 / brightBias)
      val seen = read(brightBias, dark -> ((1 - share) * 1_000_000_000).toInt, bright -> (share * 1_000_000_000).toInt)
      assert(isNear(seen, expected), s"$dark, $bright, $share, $brightBias")
    }
  }

  test("0 is the mean of the logarithm, small powers come to it, and more of the power never reads less") {
    val random = new Random(1)
    val counts = Seq.tabulate(300)(i => (200 + 2 * i) -> random.nextInt(100_000))
    val cut = 0.1 * counts.map(_(1).toDouble).sum
    val ends = counts.scanLeft(0.0)((below, count) => below + count(1))
    val taken = counts.zip(ends.zip(ends.tail)).map { case ((bin, _), (from, to)) => bin -> Math.max(Math.min(to, ends.last - cut) - Math.max(from, cut), 0.0) }
    val ofLogarithm = nitsOf(taken.map((bin, amount) => bin * amount).sum / taken.map(_(1)).sum)

    assert(isNear(read(0, counts*), ofLogarithm))
    for (brightBias <- Seq(Double.MinPositiveValue, 1e-300, 1e-100, 1e-15, 1e-12)) assert(isNear(read(brightBias, counts*), ofLogarithm), brightBias)
    val readings = (0 to 100).map(i => read(0.01 * i, counts*))
    assert(readings.zip(readings.tail).forall((less, more) => more > less && more < 1.2 * less))
  }
}
