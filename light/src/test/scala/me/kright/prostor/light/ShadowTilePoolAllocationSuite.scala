package me.kright.prostor.light

import me.kright.prostor.light.shadow.ShadowTilePool
import me.kright.prostor.vulkan.struct.ThreadAllocations
import org.scalatest.funsuite.AnyFunSuite

class ShadowTilePoolAllocationSuite extends AnyFunSuite {
  test("nothing is allocated for tiles that are taken and given back") {
    val tiles = new ShadowTilePool("test/tiles", ShadowTilePool.maxPages / 1024)
    for (_ <- 1 until ShadowTilePool.maxPages / 1024) tiles.take(2048)

    def churn(): Unit = {
      var i = 0
      while (i < 1000) {
        val tile = tiles.take(64 << i % 6)
        if (tiles.hasRoom(64) || tiles.takenTexels > 0) tiles.give(tile)
        i += 1
      }
    }
    for (_ <- 0 until 100) churn()
    assert(ThreadAllocations.during(churn()) == 0)
  }
}
