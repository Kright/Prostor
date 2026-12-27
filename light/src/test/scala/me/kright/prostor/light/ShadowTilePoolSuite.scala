package me.kright.prostor.light

import me.kright.prostor.light.shadow.{ShadowTile, ShadowTilePool}

import org.scalatest.funsuite.AnyFunSuite

import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class ShadowTilePoolSuite extends AnyFunSuite {
  private val sides = Seq(64, 128, 256, 512, 1024, 2048)

  private def pool(pages: Int) = new ShadowTilePool("test/tiles", pages)

  for (side <- sides) test(s"a page is filled by tiles of $side to all its borders, each cell once, and emptied") {
    val tiles = pool(pages = 1)
    val count = (2048 / side) * (2048 / side)
    val taken = ArrayBuffer.fill(count)(tiles.take(side))
    assert(taken.forall(tile => tile.side == side && tile.page == 0))
    assert(taken.map(tile => (tile.x, tile.y)).toSet == (for (x <- 0 until 2048 by side; y <- 0 until 2048 by side) yield (x, y)).toSet)
    assert(sides.forall(!tiles.hasRoom(_)) && tiles.takenTexels == 2048 * 2048)
    val order = new Random(side).shuffle(taken)
    order.foreach(tiles.give)
    assert(tiles.isEmpty(0) && tiles.takenTexels == 0 && tiles.take(2048).side == 2048)
  }

  test("a page that is shut has no tiles, those that have some go on, and it is as empty as before when it opens") {
    val tiles = pool(pages = 3)
    val first = tiles.take(1024)
    tiles.shut(1)
    tiles.shut(2)
    tiles.shut(2)
    assert(tiles.openPages == 1 && tiles.texels == 2048 * 2048 && tiles.isShut(1) && !tiles.isShut(0) && !tiles.hasRoom(2048))
    val others = ArrayBuffer.fill(3)(tiles.take(1024))
    assert(others.forall(_.page == 0) && !tiles.hasRoom(64))
    assert(intercept[IllegalStateException](tiles.shut(0)).getMessage.nn.contains("has tiles"))
    (others :+ first).foreach(tiles.give)
    assert(tiles.isEmpty(0) && !tiles.isEmpty(1))
    tiles.reopen()
    assert(tiles.openPages == 3 && ArrayBuffer.fill(3)(tiles.take(2048).page).toSet == Set(0, 1, 2) && !tiles.hasRoom(64))
  }

  test("tiles lie by the curve of Morton: right, down, right") {
    val tiles = pool(pages = 1)
    val places = ArrayBuffer.fill(6)(tiles.take(512)).map(tile => (tile.x, tile.y))
    assert(places == Seq((0, 0), (512, 0), (0, 512), (512, 512), (1024, 0), (1536, 0)))
  }

  test("a small tile goes where the least is broken: into a quarter that is begun, a page that is begun") {
    val tiles = pool(pages = 3)
    val large = tiles.take(1024)
    val small = tiles.take(64)
    val page = tiles.take(2048)
    assert(page.page == 1 && small.page == 0 && small.x == 1024 && small.y == 0)
    val next = tiles.take(64)
    assert(next.page == 0 && next.x == 1088 && next.y == 0)
    tiles.give(large)
    val another = tiles.take(128)
    assert(another.x == 1152 && another.y == 0)
    assert(tiles.isEmpty(2) && tiles.hasRoom(2048))

    val begun = pool(pages = 2)
    val first = begun.take(2048)
    begun.take(1024)
    begun.give(first)
    assert(begun.take(64).page == 1 && begun.isEmpty(0))
  }

  test("sizes mixed at random for long never overlap, and there is room exactly where a free square of the size is") {
    for (seed <- 0 until 10) {
      val random = new Random(seed)
      val pages = 3
      val tiles = pool(pages)
      val cells = Array.fill(pages)(new Array[Boolean](32 * 32))
      val taken = ArrayBuffer[ShadowTile]()

      def cellsOf(tile: ShadowTile): Seq[Int] =
        for (y <- tile.y / 64 until (tile.y + tile.side) / 64; x <- tile.x / 64 until (tile.x + tile.side) / 64) yield y * 32 + x

      def isRoom(side: Int): Boolean = {
        val length = side / 64
        cells.exists(page => (0 until 32 by length).exists(y => (0 until 32 by length).exists(x =>
          (0 until length * length).forall(i => !page((y + i / length) * 32 + x + i % length)))))
      }

      for (step <- 0 until 4000) {
        if (random.nextInt(100) < 55 || taken.isEmpty) {
          val side = 64 << Math.min(random.nextInt(6), random.nextInt(6))
          assert(tiles.hasRoom(side) == isRoom(side))
          if (tiles.hasRoom(side)) {
            val tile = tiles.take(side)
            assert(tile.side == side && tile.x % side == 0 && tile.y % side == 0)
            for (cell <- cellsOf(tile)) {
              assert(!cells(tile.page)(cell), s"${tile.text} overlaps")
              cells(tile.page)(cell) = true
            }
            taken += tile
          } else intercept[IllegalStateException](tiles.take(side))
        } else {
          val tile = taken.remove(random.nextInt(taken.size))
          tiles.give(tile)
          for (cell <- cellsOf(tile)) cells(tile.page)(cell) = false
        }
        assert(tiles.takenTexels == cells.map(_.count(identity)).sum * 4096L)
      }
      taken.foreach(tiles.give)
      assert((0 until pages).forall(tiles.isEmpty))
    }
  }

  test("from the largest to the least tiles fit into an empty pool as long as their area does") {
    for (seed <- 0 until 200) {
      val random = new Random(seed)
      val tiles = pool(pages = 4)
      var left = 4 * 32 * 32
      val levels = ArrayBuffer[Int]()
      while (left > 0) {
        val level = Math.min(random.nextInt(6), random.nextInt(6))
        if (1 << 2 * level <= left) {
          levels += level
          left -= 1 << 2 * level
        }
      }
      levels.sorted.reverse.foreach(level => tiles.take(64 << level))
      assert(!tiles.hasRoom(64))
    }
  }

  test("a town walked through for long: how full pages are when a tile finds no room") {
    val random = new Random(3)
    val tiles = pool(pages = 10)
    val taken = ArrayBuffer[ShadowTile]()
    val shares = ArrayBuffer[Double]()
    for (_ <- 0 until 100_000) {
      val side = 64 << Math.min(5, (-Math.log(1 - random.nextDouble()) * 1.2).toInt)
      if (tiles.hasRoom(side)) taken += tiles.take(side)
      else {
        shares += tiles.takenTexels / (10.0 * 2048 * 2048)
        while (!tiles.hasRoom(side)) tiles.give(taken.remove(random.nextInt(taken.size)))
        taken += tiles.take(side)
      }
      if (random.nextInt(3) == 0) tiles.give(taken.remove(random.nextInt(taken.size)))
    }
    val sorted = shares.sorted
    info(f"${shares.size} times no room; taken then, the median ${sorted(sorted.size / 2)}%.2f, a hundredth under ${sorted(sorted.size / 100)}%.2f")
    assert(sorted(sorted.size / 100) > 0.5)
  }

  test("a tile of 4096 takes four empty pages, wherever they are, and gives them back") {
    val tiles = pool(pages = 6)
    val whole = Seq.fill(6)(tiles.take(2048))
    for (page <- Seq(0, 2, 3)) tiles.give(whole(page))
    val small = tiles.take(64)
    tiles.give(whole(5))
    assert(!tiles.hasRoom(4096) && intercept[IllegalStateException](tiles.take(4096)).getMessage.nn.contains("no room for a tile of side 4096"))
    tiles.give(small)
    val large = tiles.take(4096)
    assert(large.side == 4096 && large.x == 0 && large.y == 0 && large.page == 0 && large.text == "4096x4096 at (0, 0) of page 0")
    assert(!tiles.hasRoom(64) && tiles.takenTexels == tiles.texels && !Seq(0, 2, 3, 5).exists(tiles.isEmpty))
    tiles.give(whole(1))
    assert(tiles.take(1024).page == 1)
    tiles.give(large)
    assert(Seq(0, 2, 3, 5).forall(tiles.isEmpty) && tiles.hasRoom(4096))
    intercept[IllegalArgumentException](tiles.give(large))
  }

  test("what is not taken is not given back, and a side that is none is refused") {
    val tiles = pool(pages = 2)
    val tile = tiles.take(256)
    val whole = tiles.take(2048)
    tiles.give(tile)
    val message = intercept[IllegalArgumentException](tiles.give(tile)).getMessage
    assert(message == "test/tiles: the tile 256x256 at (0, 0) of page 0 is given back and is not taken")
    tiles.take(128)
    intercept[IllegalArgumentException](tiles.give(tile))
    val three = pool(pages = 3)
    val third = Seq.fill(3)(three.take(2048)).last
    intercept[IllegalArgumentException](tiles.give(third))
    for (side <- Seq(0, -64, 32, 96, 8192, Int.MinValue)) intercept[IllegalArgumentException](tiles.hasRoom(side))
    tiles.give(whole)
    assert(intercept[IllegalStateException] {
      tiles.take(2048)
      tiles.take(2048)
    }.getMessage == "test/tiles: no room for a tile of side 2048, 4210688 texels of 8388608 in 2 pages are taken: ask `hasRoom` first")
  }

  test("tiles are numbers up to the last page") {
    val tiles = pool(ShadowTilePool.maxPages / 1024)
    val last = Array.fill(ShadowTilePool.maxPages / 1024)(tiles.take(2048)).last
    assert(last.page == ShadowTilePool.maxPages / 1024 - 1 && last.side == 2048)
    val far = ShadowTile(ShadowTilePool.maxPages - 1, level = 0, code = 1023)
    assert(far.page == ShadowTilePool.maxPages - 1 && far.x == 1984 && far.y == 1984 && far.side == 64)
  }
}
