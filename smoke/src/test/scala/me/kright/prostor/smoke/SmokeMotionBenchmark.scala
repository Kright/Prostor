package me.kright.prostor.smoke

import java.util.Arrays

/** The time of an `advance` of 1/60 s: sbt "smoke/Test/runMain me.kright.prostor.smoke.smokeMotionBenchmark 4" */
@main def smokeMotionBenchmark(cars: Int): Unit = {
  val motion = new SmokeMotion(4096)
  val drifts = Array.tabulate(cars)(i => new TestDrift(motion, radius = 12 + 5 * i))
  val times = new Array[Long](600)
  for (round <- 1 to 6) {
    for (i <- times.indices) {
      val start = System.nanoTime()
      drifts.foreach(_.tell(1.0 / 60))
      motion.advance(1.0 / 60)
      times(i) = System.nanoTime() - start
    }
    Arrays.sort(times)
    println(f"round $round: ${motion.size} puffs, ${times(300) / 1e6}%.3f ms, the 95th of a hundred ${times(570) / 1e6}%.3f ms")
  }
}
