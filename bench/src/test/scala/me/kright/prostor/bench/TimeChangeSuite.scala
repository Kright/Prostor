package me.kright.prostor.bench

import org.scalatest.funsuite.AnyFunSuiteLike

import scala.collection.immutable.ArraySeq
import scala.util.Random

class TimeChangeSuite extends AnyFunSuiteLike {
  private val runs = 4000

  /** times of a pass of half a millisecond on a machine that is slower for a while now and then */
  private def told(share: Double, seed: Int): Double = {
    val random = new Random(seed)

    def turn(ns: Double, slowness: Double): Double = ns * (1 + slowness + 0.004 * random.nextGaussian()) + (if (random.nextInt(10) == 0) 30_000 * random.nextDouble() else 0)

    val seen = (0 until runs).count { _ =>
      val turns = ArraySeq.fill(12) {
        val slowness = if (random.nextInt(4) == 0) 0.2 * random.nextDouble() else 0
        (turn(500_000, slowness), turn(500_000 * (1 + share), slowness))
      }
      TimeChange.of(turns.map(_._1), turns.map(_._2)).isSeen(TimeLimit.gpu)
    }
    seen.toDouble / runs
  }

  test("the noise of a busy machine is no change") {
    assert(told(share = 0, seed = 1) < 0.001)
  }

  test("three hundredths more or less are seen through it") {
    assert(told(share = 0.03, seed = 2) > 0.9)
    assert(told(share = -0.03, seed = 3) > 0.9)
  }

  test("a change is that of the median, by its sign") {
    val before = ArraySeq(100e3, 110e3, 90e3, 100e3, 100e3)
    val change = TimeChange.of(before, before.map(_ * 1.5))
    assert(Math.abs(change.share - 0.5) < 1e-9 && change.before == 100e3 && change.after == 150e3)
    assert(change.isSeen(TimeLimit.gpu) && !change.isLike(TimeChange.of(before, before.map(_ * 0.5))))
  }

  test("a few microseconds are worth a word only if they are a tenth of the pass") {
    def isSeen(ns: Double, more: Double): Boolean = {
      val before = ArraySeq.fill(12)(ns)
      TimeChange.of(before, before.map(_ + more)).isSeen(TimeLimit.gpu)
    }

    assert(!isSeen(ns = 1.9e3, more = 1.9e3))
    assert(isSeen(ns = 11e3, more = 2.4e3))
    assert(!isSeen(ns = 42e3, more = 2.1e3))
    assert(isSeen(ns = 200e3, more = 5.1e3))
  }
}
