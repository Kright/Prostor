package me.kright.prostor.engine

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class FrameClockSuite extends AnyFunSuite {
  /** the times given to frames that begin at `begins`, seconds; the first frame has none before it */
  private def timesOf(begins: Seq[Double]): Seq[Double] = {
    val clock = new FrameClock
    begins.map { begin =>
      clock.tick(Math.round(begin * 1e9) + 5_000_000_000L)
      clock.dt
    }
  }

  private def spread(times: Seq[Double]): Double = times.max - times.min

  test("frames of an even pace whose thread wakes up to 1 ms late: their times differ seven times less than what is measured, at any rate") {
    val random = new Random(1)
    for (hz <- Seq(60, 90, 119.88, 144)) {
      val begins = Seq.tabulate(2000)(i => i / hz + random.nextDouble() * 1e-3)
      val times = timesOf(begins)
      val measured = begins.zip(begins.drop(1)).map((before, now) => now - before)
      assert(spread(measured.drop(100)) > 1.8e-3)
      assert(spread(times.drop(100)) < 0.25e-3, s"$hz Hz")
      assert(times.drop(100).forall(time => Math.abs(time - 1 / hz) < 0.2e-3), s"$hz Hz")
    }
  }

  test("the sum of the times never leaves the real time by more than a quarter of a frame, in an hour of them") {
    val random = new Random(2)
    val begins = Seq.tabulate(120 * 3600)(i => i / 119.88 + random.nextDouble() * 1e-3)
    val sums = timesOf(begins).scanLeft(0.0)(_ + _).drop(1)
    val worst = begins.zip(sums).map((begin, sum) => Math.abs(begin - begins.head - sum)).max
    assert(worst < 0.25 / 119.88 + 1e-3)
    assert(Math.abs(begins.last - begins.head - sums.last) < 2e-3)
  }

  test("a frame that missed the display once gets two periods, those after it one again") {
    val random = new Random(3)
    val begins = Seq.tabulate(400)(i => (if (i < 200) i else i + 1) / 120.0 + random.nextDouble() * 0.5e-3)
    val times = timesOf(begins)
    assert(Math.abs(times(200) - 2 / 120.0) < 0.3e-3)
    assert((times.slice(100, 200) ++ times.drop(201)).forall(time => Math.abs(time - 1 / 120.0) < 0.2e-3))
  }

  test("a pace that changes for good is taken after two frames, faster and slower, and the sum holds") {
    for ((before, after) <- Seq((1 / 120.0, 1 / 85.0), (1 / 85.0, 1 / 120.0), (1 / 60.0, 1 / 1000.0), (1 / 1000.0, 1 / 60.0))) {
      val begins = Seq.iterate((0.0, 0), 300)((time, i) => (time + (if (i < 150) before else after), i + 1)).map(_._1)
      val times = timesOf(begins)
      assert(times.drop(156).forall(time => Math.abs(time - after) < 0.02 * after), s"$before, $after: ${times.slice(148, 160)}")
      assert(Math.abs(times.sum - begins.last) < 0.25 * after)
    }
  }

  test("the new pace is as even as the old one was, though the thread wakes late") {
    val random = new Random(5)
    val begins = Seq.iterate((0.0, 0), 600)((time, i) => (time + (if (i < 150) 1 / 120.0 else 1 / 85.0), i + 1)).map(_._1 + random.nextDouble() * 1e-3)
    assert(timesOf(begins).drop(300).forall(time => Math.abs(time - 1 / 85.0) < 0.25e-3))
  }

  test("frames of an uneven pace: no time is lost or below zero") {
    val random = new Random(4)
    val begins = Seq.iterate(0.0, 5000)(_ + random.between(0.0001, 0.03))
    val sums = timesOf(begins).scanLeft(0.0)(_ + _).drop(1)
    assert(sums.zip(sums.drop(1)).forall(_ <= _))
    assert(begins.zip(sums).forall((begin, sum) => Math.abs(begin - sum) < 0.01))
  }

  test("where the screen has a variable rate each frame gets the time that has passed, at a pace near an even one too; an even one is learned again after it") {
    val random = new Random(6)
    val begins = Seq.iterate(0.0, 600)(_ + random.between(0.9, 1.1) / 80)
    val clock = new FrameClock
    for ((begin, before) <- begins.zip(0.0 +: begins)) {
      clock.tick(Math.round(begin * 1e9), isEven = false)
      assert(Math.abs(clock.dt - (begin - before)) < 2e-9)
    }
    val times = for (i <- 1 to 200) yield {
      clock.tick(Math.round((begins.last + i / 80.0 + random.nextDouble() * 1e-3) * 1e9))
      clock.dt
    }
    assert(times.drop(100).forall(time => Math.abs(time - 1 / 80.0) < 0.25e-3))
  }

  test("the first frame gets no time, and a stall of ten minutes a tenth of a second; the pace is known after it") {
    val begins = Seq.tabulate(300)(i => i / 120.0 + (if (i < 200) 0.0 else 600.0))
    val times = timesOf(begins)
    assert(times.head == 0.0 && times(200) == 0.1)
    assert(times.drop(201).forall(time => Math.abs(time - 1 / 120.0) < 1e-6))
  }
}
