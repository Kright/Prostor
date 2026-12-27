package me.kright.prostor.light

import me.kright.prostor.light.sun.BlockSet

import org.scalatest.funsuite.AnyFunSuite

class BlockSetSuite extends AnyFunSuite {
  test("blocks of a row that go past its end are at its beginning") {
    for (side <- Seq(8, 32, 64); first <- 0 until side; count <- 1 to side) {
      val expected = new BlockSet(side)
      for (i <- 0 until count) expected.add((first + i) % side, 0)
      assert(BlockSet.wrapped(first, count, side) == expected.rows(0), s"$count from $first of $side")
    }
  }
}
