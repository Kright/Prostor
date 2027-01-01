package me.kright.prostor.region.traffic

import com.sun.management.ThreadMXBean
import org.scalatest.funsuite.AnyFunSuite

import java.lang.management.ManagementFactory

class TrafficAllocationSuite extends AnyFunSuite {
  test("cars that drive, turn, are put anew and go round what is in their way take no memory") {
    val traffic = TrafficTown.cars(TrafficTown.streets(), 150)
    val threads = ManagementFactory.getThreadMXBean.asInstanceOf[ThreadMXBean]
    val lives = traffic.lives.sum
    val quiet = Iterator.range(0, 200).exists { _ =>
      val before = threads.getCurrentThreadAllocatedBytes
      var turn = 0
      while (turn < 300) {
        traffic.obstacles.clear()
        traffic.obstacles.addLong(100 * Math.sin(turn * 0.02), 20, 0, 1, 0, length = 4.5, width = 1.8, 3, 0)
        // the eye goes round, so that some are left behind
        traffic.follow(1.0 / 60, eyeX = 4000 * Math.sin(turn * 0.02), eyeZ = 0)
        turn += 1
      }
      threads.getCurrentThreadAllocatedBytes - before < 200
    }
    assert(traffic.lives.sum > lives)
    assert(quiet)
  }
}
