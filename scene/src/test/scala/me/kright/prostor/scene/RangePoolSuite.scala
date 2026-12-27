package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.scene.gpu.RangePool
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class RangePoolSuite extends AnyFunSuite {
  private final case class Taken(first: Int, count: Int)

  test("the shortest hole that is long enough is taken, the lowest of equal ones, one number from the lowest of all; neighbours are joined, the end goes back") {
    val pool = new RangePool("test/numbers", limit = 100)
    val firsts = Seq(10, 5, 20, 5, 10).map(pool.take)
    assert(firsts == Seq(0, 10, 15, 35, 40))
    pool.give(35, 5)
    pool.give(10, 5)
    assert(pool.holeCount == 2 && pool.taken == 40 && pool.end == 50)
    assert(pool.take(6) == 50)
    assert(pool.take(3) == 10 && pool.take(1) == 13 && pool.take(4) == 35)
    pool.give(20, 3)
    assert(pool.take(1) == 14 && pool.take(1) == 20 && pool.take(1) == 21 && pool.take(1) == 22 && pool.take(1) == 39)
    assert(pool.holeCount == 0)

    pool.give(0, 10)
    pool.give(15, 20)
    pool.give(10, 5)
    assert(pool.holeCount == 1 && pool.take(35) == 0)
    pool.give(0, 35)
    pool.give(40, 16)
    pool.give(35, 5)
    assert(pool.holeCount == 0 && pool.end == 0 && pool.taken == 0)
  }

  test("part of a range may be given back") {
    val pool = new RangePool("test/numbers", limit = 10)
    pool.take(10)
    pool.give(3, 4)
    assert(pool.taken == 6 && pool.take(4) == 3)
  }

  test("random takes and gives against an array of flags: the best fit, nothing given twice") {
    val limit = 5000
    for (seed <- 0 until 20) {
      val random = new Random(seed)
      val pool = new RangePool("test/numbers", limit)
      val flags = new Array[Boolean](limit)
      val ranges = ArrayBuffer[Taken]()
      for (_ <- 0 until 3000) {
        if (ranges.isEmpty || random.nextInt(100) < 52) {
          val count = 1 + random.nextInt(if (random.nextInt(10) == 0) 200 else 20)
          val expected = bestFit(flags, count)
          if (expected < 0) intercept[IllegalStateException](pool.take(count))
          else {
            assert(pool.take(count) == expected)
            java.util.Arrays.fill(flags, expected, expected + count, true)
            ranges += Taken(expected, count)
          }
        } else {
          val range = ranges.remove(random.nextInt(ranges.size))
          pool.give(range.first, range.count)
          java.util.Arrays.fill(flags, range.first, range.first + range.count, false)
        }
        assert(pool.end == flags.lastIndexOf(true) + 1)
        assert(pool.taken == flags.count(identity))
        assert(pool.holeCount == holesIn(flags, pool.end))
        if (random.nextInt(50) == 0) {
          val longest = pool.longest
          assert((longest == 0 || bestFit(flags, longest) >= 0) && bestFit(flags, longest + 1) < 0)
        }
      }
      ranges.foreach(range => pool.give(range.first, range.count))
      assert(pool.end == 0 && pool.holeCount == 0 && pool.taken == 0)
    }
  }

  test("what is not taken is not given back: twice, across a hole, past the end, nothing") {
    val pool = new RangePool("test/numbers", limit = 100)
    pool.take(50)
    pool.give(10, 10)
    pool.give(30, 10)
    for ((first, count) <- Seq((10, 10), (12, 2), (5, 6), (19, 2), (5, 30), (45, 6), (50, 1), (-1, 2), (0, 0), (1, Int.MaxValue))) {
      val message = intercept[IllegalArgumentException](pool.give(first, count)).getMessage
      assert(message == s"test/numbers: $count numbers from $first are given back and are not taken")
    }
    assert(pool.taken == 30 && pool.holeCount == 2)
  }

  test("past the limit it says what is free") {
    val pool = new RangePool("scene/versions", limit = 100)
    pool.take(90)
    pool.give(10, 20)
    val message = intercept[IllegalStateException](pool.take(21)).getMessage
    assert(message == "scene/versions: no room for 21 in a row, 70 of 100 are taken, 10 are free at the end, the rest in 1 holes")
    assert(pool.take(10) == 10 && pool.take(10) == 20 && pool.take(10) == 90)
  }

  test("the longest that would be taken is told") {
    val pool = new RangePool("test/numbers", limit = 100)
    assert(pool.longest == 100)
    pool.take(90)
    pool.give(10, 20)
    pool.give(40, 30)
    assert(pool.longest == 30)
    pool.give(70, 20)
    assert(pool.longest == 60)
    pool.take(60)
    assert(pool.longest == 20)
  }

  test("meshes that come and go for long leave the pool not much longer than what is taken") {
    val random = new Random(7)
    val pool = new RangePool("test/vertices", limit = 1 << 30)
    val ranges = ArrayBuffer[Taken]()

    def add(): Unit = {
      val count = (100 * Math.exp(random.nextGaussian() * 1.5)).toInt + 3
      ranges += Taken(pool.take(count), count)
    }

    for (_ <- 0 until 2000) add()
    val started = System.nanoTime()
    val rounds = 200_000
    for (_ <- 0 until rounds) {
      val range = ranges.remove(random.nextInt(ranges.size))
      pool.give(range.first, range.count)
      add()
    }
    val lost = 1 - pool.taken.toDouble / pool.end
    info(f"after $rounds changes of 2000 meshes ${100 * lost}%.1f %% of the pool lie in ${pool.holeCount} holes, " +
      f"${(System.nanoTime() - started) / 1000.0 / rounds}%.2f us a change")
    assert(lost < 0.25)
  }

  private def bestFit(flags: Array[Boolean], count: Int): Int = {
    val holes = ArrayBuffer[Taken]()
    val end = flags.lastIndexOf(true) + 1
    var free = 0
    for (i <- FastRange(end)) {
      if (!flags(i)) free += 1
      else {
        if (free >= count) holes += Taken(i - free, free)
        free = 0
      }
    }
    if (holes.isEmpty) { if (flags.length - end >= count) end else -1 }
    else if (count == 1) holes.head.first
    else holes.minBy(_.count).first
  }

  private def holesIn(flags: Array[Boolean], end: Int): Int = {
    (0 until end).count(i => !flags(i) && (i == 0 || flags(i - 1)))
  }
}
