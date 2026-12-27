package me.kright.prostor.engine

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class FixedStepSuite extends AnyFunSuite {
  test("ten hours of uneven frames: as many steps as fit into the time, and the share is what is left") {
    val random = new Random(5)
    val physics = new FixedStep(1.0 / 240)
    var time = 0.0
    var steps = 0L
    var worst = 0.0
    while (time < 36_000) {
      val dt = random.between(0.0, 0.02)
      time += dt
      physics.advance(dt)(steps += 1)
      worst = Math.max(worst, Math.abs(time - (steps + physics.share) / 240))
      assert(physics.share >= 0 && physics.share < 1)
    }
    assert(worst < 1e-6)
    assert(steps > 36_000 * 240 - 2)
  }

  test("a long pause, a stall and steps slower than their time: no more than the longest time is caught up in a frame") {
    val physics = new FixedStep(0.01, longest = 0.1)
    var steps = 0
    physics.advance(3600)(steps += 1)
    assert(steps == 10 || steps == 9)
    steps = 0
    physics.advance(0.01)(steps += 1)
    assert(steps <= 2)

    val costOfStep = 0.02
    var dt = 0.01
    for (_ <- 0 until 1000) {
      steps = 0
      physics.advance(dt)(steps += 1)
      assert(steps <= 10)
      dt = steps * costOfStep
    }
  }

  test("a program on pause gives no time: no steps, and the share stays") {
    val physics = new FixedStep(0.01)
    physics.advance(0.004)(fail("no step is due"))
    val share = physics.share
    for (_ <- 0 until 1000) physics.advance(0)(fail("no step is due"))
    assert(physics.share == share && Math.abs(share - 0.4) < 1e-12)
  }

  test("a time that is none and a step that is none are refused") {
    val physics = new FixedStep(0.01)
    for (dt <- Seq(-0.001, Double.NaN)) {
      assert(intercept[IllegalArgumentException](physics.advance(dt)(())).getMessage == s"$dt s since the last call")
    }
    for (step <- Seq(0.0, -1.0, Double.NaN, 1.0)) intercept[IllegalArgumentException](new FixedStep(step))
  }
}
