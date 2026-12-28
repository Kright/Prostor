package me.kright.prostor.sound

import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class VoiceBricksSuite extends AnyFunSuite {
  private def tone(hertz: Double)(i: Int): Double = Math.sin(2 * Math.PI * hertz * i / SoundBlock.rate)

  private def meanSquare(samples: Array[Double]): Double = samples.map(x => x * x).sum / samples.length

  /** a second of it, once it has settled */
  private def heard(next: Int => Double, seconds: Double = 1): Array[Double] =
    Array.tabulate(((0.5 + seconds) * SoundBlock.rate).toInt)(next).drop(SoundBlock.rate / 2)

  /** how strong a tone is in there: 1 for `Math.sin` */
  private def strength(samples: Array[Double], hertz: Double): Double = {
    def share(wave: Double => Double): Double = samples.indices.map(i => samples(i) * wave(2 * Math.PI * hertz * i / SoundBlock.rate)).sum * 2 / samples.length
    Math.hypot(share(Math.sin), share(Math.cos))
  }

  test("a resonator lets its own tone through as loud as it is, the edges of its band 3 dB quieter, and nothing of what does not change") {
    for (hertz <- Seq(60.0, 440.0, 3000.0); octaves <- Seq(0.2, 1.0, 2.0)) {
      def of(tone: Int => Double): Double = {
        val pipe = new Resonator(hertz, octaves)
        Math.sqrt(2 * meanSquare(heard(i => pipe.next(tone(i)))))
      }
      assert(Math.abs(of(tone(hertz)) - 1) < 0.01)
      for (edge <- Seq(-0.5, 0.5)) assert(Math.abs(of(tone(hertz * Math.pow(2, edge * octaves))) - Math.sqrt(0.5)) < 0.03, s"$hertz Hz, $octaves octaves")
      assert(of(_ => 1) < 1e-6)
    }
  }

  test("a silencer lets through what is low, half the power at its frequency, and 12 dB less for each octave above") {
    for (hertz <- Seq(200.0, 2500.0)) {
      def db(tone: Double): Double = {
        val wool = new Silencer(hertz)
        10 * Math.log10(2 * meanSquare(heard(i => wool.next(this.tone(tone)(i)))))
      }
      assert(Math.abs(db(hertz / 8)) < 0.1 && Math.abs(db(hertz) + 3) < 0.1, s"$hertz Hz")
      assert(Math.abs(db(2 * hertz) + 12.3) < 1 && Math.abs(db(4 * hertz) + 24.1) < 4, s"$hertz Hz: ${db(2 * hertz)}, ${db(4 * hertz)}")
    }
  }

  test("what has rung out is silent: no numbers next to 0 are left behind, which take a hundred times as long on some processors") {
    val (pipe, wool) = (new Resonator(hertz = 60, octaves = 0.1), new Silencer(hertz = 100))
    for (next <- Seq(pipe.next, wool.next)) {
      val late = Array.tabulate(20 * SoundBlock.rate)(i => next(if (i < 1000) tone(60)(i) else 0))
      assert(late.forall(x => x == 0 || Math.abs(x) > 1e-30) && late.takeRight(SoundBlock.rate).forall(_ == 0))
    }
  }

  test("a band of a recording has the level of what lies in it, and all of them together the level of the whole") {
    val hiss = new NoiseBand(hertz = 3000, octaves = 3, seed = 4)
    val samples = Array.tabulate(2 * SoundBlock.rate)(i => (0.1 * tone(700)(i) + 0.02 * hiss.next()).toFloat)
    val recording = new SoundRecording(samples, new Array[Float](samples.length))
    assert(Math.abs(recording.bandDb(600, 800) - (10 * Math.log10(0.01 / 4))) < 0.1)
    val bands = Seq(0.0, 600.0, 800.0, 3000.0, 24_000.0)
    val sum = bands.zip(bands.tail).map((low, high) => Math.pow(10, recording.bandDb(low, high) / 10)).sum
    assert(Math.abs(10 * Math.log10(sum) - recording.levelDb()) < 0.1)
    assert(recording.bandDb(2000, 4000, from = 0.5, to = 1.5) < recording.bandDb(600, 800) - 15)
  }

  test("a noise has a mean square of 1 whatever its band, lies there, and is another one for another seed") {
    for (hertz <- Seq(50.0, 800.0, 6000.0); octaves <- Seq(0.5, 2.0)) {
      val noise = new NoiseBand(hertz, octaves, seed = 3)
      assert(Math.abs(10 * Math.log10(meanSquare(heard(_ => noise.next(), seconds = 30)))) < 0.5, s"$hertz Hz, $octaves octaves")
    }
    val (one, same, other) = (new NoiseBand(500, 1, seed = 1), new NoiseBand(500, 1, seed = 1), new NoiseBand(500, 1, seed = 2))
    val samples = Array.fill(1000)((one.next(), same.next(), other.next()))
    assert(samples.forall((a, b, _) => a == b) && samples.exists((a, _, c) => Math.abs(a - c) > 0.1))
  }

  test("pushes come as many in a round as told; those that are not alike, or not evenly apart, let the round itself be heard") {
    val rounds = 25.0
    def of(train: PulseTrain): Array[Double] = {
      train.unevenness = 0
      heard(_ => train.next(rounds / SoundBlock.rate))
    }
    val alike = of(PulseTrain.even(ArraySeq.fill(4)(1.0), seed = 1))
    assert(strength(alike, 4 * rounds) > 0.2 && strength(alike, rounds) < 1e-3 && strength(alike, 2 * rounds) < 1e-3)
    val unlike = of(PulseTrain.even(ArraySeq(1.0, 0.8, 1.1, 0.9), seed = 1))
    val apart = of(new PulseTrain(places = ArraySeq(0.0, 0.27, 0.49, 0.76), strengths = ArraySeq.fill(4)(1.0), seed = 1))
    assert(strength(unlike, 2 * rounds) > 0.02 && strength(apart, rounds) > 0.01)
    assert(alike.min == 0 && Math.abs(alike.max - 1) < 0.01)
  }

  test("an uneven train never repeats a round, and neither its pushes nor their edges leap") {
    val train = PulseTrain.even(ArraySeq(1.0, 1.0), seed = 5)
    train.unevenness = 0.2
    val samples = heard(_ => train.next(50.0 / SoundBlock.rate))
    val tops = samples.grouped(SoundBlock.rate / 100).map(_.max).toSeq
    assert(tops.max > 1.1 && tops.max <= 1.2 && tops.min < 0.9 && tops.min >= 0.8)
    val steps = samples.sliding(2).map(pair => Math.abs(pair(1) - pair(0))).max
    // a push rises within a twentieth of a round
    assert(steps < 1.2 * 1.6 / (0.05 * SoundBlock.rate / 50), steps)
  }

  test("a train begins at nothing, and a width and a rise that leap make no step in it: a push keeps those it began with") {
    val train = new PulseTrain(places = ArraySeq(0.0, 0.45, 0.8), strengths = ArraySeq.fill(3)(1.0), seed = 6)
    val samples = Array.tabulate(SoundBlock.rate) { i =>
      train.width = if (i / 700 % 2 == 0) 0.3 else 0.15
      train.rise = if (i / 900 % 2 == 0) 0.2 else 0.5
      train.next(20.0 / SoundBlock.rate)
    }
    assert(samples.head < 0.01 && samples.max > 0.9)
    val steps = samples.sliding(2).map(pair => Math.abs(pair(1) - pair(0))).max
    // the sharpest rise is a fiftieth of a round, 48 samples; three pushes may lie over each other
    assert(steps < 1.6 / 72, steps)
  }

  /** the tops of so many pushes of two places in turn, of 100 samples each */
  private def tops(train: PulseTrain, count: Int): Seq[Double] = Seq.fill(count)(Array.fill(100)(train.next(0.005)).max)

  private def toldTrain(shares: PulseShares): PulseTrain = {
    val train = PulseTrain.even(ArraySeq(1.0, 1.0), seed = 1)
    train.unevenness = 0
    train.width = 0.2
    train.shares = shares
    // the next push begins in the middle of the first hundred, and is of place 0
    for (_ <- 0 until 150) train.next(0.005)
    train
  }

  private def areNear(some: Seq[Double], others: Double*): Boolean = some.size == others.size && some.zip(others).forall((one, other) => Math.abs(one - other) < 0.02)

  test("a push that is told to come later does, by that part of a round and from its next beginning on, and ends before it begins again") {
    def pushes(later: Double): Array[Double] = {
      val train = new PulseTrain(ArraySeq(0.0, 0.5), ArraySeq(1.0, 1.0), seed = 1)
      train.width = 0.2
      train.unevenness = 0
      train.later(1) = later
      Array.fill(4000)(train.next(rounds = 0.001))
    }
    val (usual, late) = (pushes(0), pushes(0.2))
    for (round <- 1 until 3) {
      val at = 1000 * round
      assert((at until at + 400).forall(i => late(i) == usual(i)) && (at + 400 until at + 1000).forall(i => Math.abs(late(i) - usual(i - 200)) < 1e-9))
    }
    val latest = pushes(5)
    assert((2200 until 2600).forall(i => Math.abs(latest(i) - usual(i - 800)) < 1e-9))
  }

  test("each push takes the next share that is told of its place, in the order told, and has its own strength when none is there") {
    val shares = new PulseShares(2)
    val train = toldTrain(shares)
    assert(areNear(tops(train, 2), 1, 1))
    for (share <- Seq(0.5, 0.0, 0.3)) shares.tell(0, share)
    shares.tell(1, 0.8)
    assert(areNear(tops(train, 8), 0.5, 0.8, 0, 1, 0.3, 1, 1, 1))
  }

  test("of more shares than are kept the newest are heard, and what is no share is a misfire") {
    val shares = new PulseShares(2)
    val train = toldTrain(shares)
    for (i <- 1 to 20) shares.tell(0, 0.04 * i)
    shares.tell(1, Double.NaN)
    val seen = tops(train, 20)
    assert(areNear(seen.indices.filter(_ % 2 == 0).map(seen(_)), (13 to 20).map(0.04 * _) ++ Seq(1.0, 1.0)*))
    assert(Math.abs(seen(1)) < 1e-9 && Math.abs(seen(3) - 1) < 0.02)
  }

  test("a train that goes on from another one pushes where that one would have, with as many places or with others") {
    def train(pushes: Int): PulseTrain = {
      val made = PulseTrain.even(ArraySeq.fill(pushes)(1.0), seed = 1)
      made.unevenness = 0
      made.width = 0.2
      made
    }
    val (before, alone) = (train(2), train(2))
    for (_ <- 0 until 730) assert(before.next(0.002) == alone.next(0.002))
    val (alike, four) = (train(2), train(4))
    alike.goOnFrom(before)
    four.goOnFrom(before)
    val seen = Seq.fill(2000)((alone.next(0.002), alike.next(0.002), four.next(0.002)))
    assert(seen.forall((one, other, _) => Math.abs(one - other) < 1e-9))
    assert(seen.drop(500).forall((one, _, more) => more >= one - 1e-9))
  }

  test("a train without pushes, or with a place outside of its round, is refused") {
    intercept[IllegalArgumentException](PulseTrain.even(ArraySeq.empty, seed = 1))
    intercept[IllegalArgumentException](new PulseTrain(ArraySeq(0.0, 1.0), ArraySeq(1.0, 1.0), seed = 1))
    intercept[IllegalArgumentException](new PulseTrain(ArraySeq(0.0), ArraySeq(1.0, 1.0), seed = 1))
  }
}
