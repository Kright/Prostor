package me.kright.prostor.loading

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class GrainStepSuite extends AnyFunSuite {
  test("a step is as fine as asked, and no finer than by √2") {
    val random = new Random(1)
    for (_ <- 0 until 10_000) {
      val grain = Math.pow(10, random.between(-5.0, 8.0))
      val step = GrainStep.grainOf(GrainStep.of(grain))
      assert(step <= grain * (1 + 1e-12) && step * Math.sqrt(2) > grain * (1 - 1e-12), grain)
    }
  }

  test("no grain is all there is, an infinite one is nothing, one past the ends is the end") {
    assert(GrainStep.of(0) == GrainStep.finest && GrainStep.grainOf(GrainStep.finest) == 0)
    assert(GrainStep.of(1e-9) == GrainStep.finest && GrainStep.of(1e30) == GrainStep.coarsest)
    assert(GrainStep.of(Double.PositiveInfinity) == GrainStep.none)
  }
}
