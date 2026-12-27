package me.kright.prostor.light

import me.kright.prostor.light.sun.{BlockRectangles, BlockSet}

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class BlockRectanglesSuite extends AnyFunSuite {
  private def random(random: Random, side: Int): BlockSet = {
    val blocks = new BlockSet(side)
    for (_ <- 0 until random.nextInt(4)) {
      val (x, y) = (random.nextInt(side), random.nextInt(side))
      for (i <- 0 to random.nextInt(side); k <- 0 to random.nextInt(side)) blocks.add((x + i) % side, (y + k) % side)
    }
    for (_ <- 0 until random.nextInt(6)) blocks.add(random.nextInt(side), random.nextInt(side))
    blocks
  }

  test("rectangles cover the blocks of the rows asked for, once each, and cross neither the side nor the seam; too many are few larger ones") {
    val numbers = new Random(1)
    for (_ <- 0 until 3000) {
      val side = 8 << numbers.nextInt(4)
      val blocks = random(numbers, side)
      val (seamX, seamY, rowsEnd) = (numbers.nextInt(side), numbers.nextInt(side), 1 + numbers.nextInt(side))
      val rectangles = new BlockRectangles(side)

      def covered: Seq[(Int, Int)] = for {
        i <- 0 until rectangles.size
        x <- rectangles.x(i) until rectangles.x(i) + rectangles.width(i)
        y <- rectangles.y(i) until rectangles.y(i) + rectangles.height(i)
      } yield (x, y)

      def requireInParts(): Unit = for (i <- 0 until rectangles.size) {
        assert((rectangles.x(i) < seamX) == (rectangles.x(i) + rectangles.width(i) <= seamX))
        assert((rectangles.y(i) < seamY) == (rectangles.y(i) + rectangles.height(i) <= seamY))
      }

      val wanted = (for (x <- 0 until side; y <- 0 until rowsEnd; if blocks.has(x, y)) yield (x, y)).toSet
      rectangles.cover(blocks, seamX, seamY, most = Int.MaxValue, rowsEnd)
      assert(covered.toSet == wanted && covered.size == wanted.size)
      requireInParts()

      val all = rectangles.size
      rectangles.cover(blocks, seamX, seamY, most = 4, rowsEnd)
      assert(wanted.subsetOf(covered.toSet) && rectangles.size <= Math.min(all, 4) && covered.forall((_, y) => y < rowsEnd))
      requireInParts()
    }
  }
}
