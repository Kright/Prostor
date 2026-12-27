package me.kright.prostor.engine

import org.scalatest.funsuite.AnyFunSuite

class FrameLimitSuite extends AnyFunSuite {
  test("no frame begins sooner than it may, after one that was late neither; without a limit there is no wait") {
    val limit = new FrameLimit
    limit.await(1_000_000_000_000L)
    var last = System.nanoTime()
    for (i <- 0 until 30) {
      if (i % 7 == 3) Thread.sleep(12)
      limit.await(4_000_000L)
      val now = System.nanoTime()
      // between the two there is the return of the one before
      assert(now - last > 3_900_000L || i == 0)
      last = now
    }
    val begun = System.nanoTime()
    for (_ <- 0 until 1000) limit.await(0)
    assert(System.nanoTime() - begun < 1_000_000_000L)
  }

  test("a screen with a variable rate is given frames a little slower than its highest one, unless the program wants fewer") {
    def rate(settings: AppSettings, refreshHz: Int): Double = 1e9 / FrameLimit.leastNs(settings, refreshHz)

    val varying = AppSettings(variableRate = true)
    for ((hz, expected) <- Seq((60, 59.0), (90, 87.8), (144, 138.5), (240, 225.0), (360, 327.3))) assert(Math.abs(rate(varying, hz) - expected) < 0.1)
    assert(Math.abs(rate(varying.copy(rateLimit = 48), 144) - 48) < 1e-3 && Math.abs(rate(varying.copy(rateLimit = 500), 144) - 138.5) < 0.1)
    assert(FrameLimit.leastNs(varying, refreshHz = 0) == 0 && FrameLimit.leastNs(AppSettings(), refreshHz = 144) == 0)
    assert(FrameLimit.leastNs(AppSettings(rateLimit = 50), refreshHz = 144) == 20_000_000L)
  }
}
