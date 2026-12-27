package me.kright.prostor.light

import me.kright.prostor.light.shadow.{ShadowAtlas, ShadowTile}
import me.kright.prostor.scene.ShadowImage
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.VulkanTestPictures.read

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class ShadowAtlasSuite extends VulkanGlslSuite {
  private val pageBytes = 2L * 2048 * 2048

  /** tiles of one page */
  private def draw(list: VulkanCommandList, atlas: ShadowAtlas, flat: FlatDepth, values: Seq[(ShadowTile, Int)]): Unit = {
    val pass = atlas.pageOf(values.head._1).continued(list)
    list.render(pass) { render =>
      for ((tile, value) <- values) {
        render.within(tile.x, tile.y, tile.side, tile.side)
        render.clearDepth(0f)
        flat.draw(render, pass, value.toFloat / FlatDepth.steps)
      }
    }
  }

  /** a row after another, 0 to 65 535 */
  private def depthsOf(image: VulkanImage)(using VulkanDevice): Array[Int] = {
    val shorts = MemorySegment.ofArray(read(image.whole)).toArray(ValueLayout.JAVA_SHORT_UNALIGNED)
    shorts.map(_ & 0xffff)
  }

  deviceTest("tiles come and go, are drawn into and copied in part, and no neighbour changes: against arrays") {
    withScope { scope =>
      val random = new Random(1)
      val atlas = scope(new ShadowAtlas("test/atlas", pageLimit = 3))
      val flat = scope(new FlatDepth(glsl))
      val rectangles = new VulkanCopyRectangles
      val expected = mutable.HashMap[ShadowTile, Array[Int]]()

      for (round <- 0 until 12) {
        device.queue.run(s"test/round $round") { list =>
          val fresh = mutable.LinkedHashMap[ShadowTile, Int]()
          for (_ <- 0 until 25) {
            val side = 64 << Math.min(random.nextInt(6), random.nextInt(6))
            while (!atlas.hasRoom(side)) {
              val tile = expected.keys.toSeq(random.nextInt(expected.size))
              expected.remove(tile)
              fresh.remove(tile)
              atlas.give(tile)
            }
            val tile = atlas.take(side)
            val value = 1 + random.nextInt(65535)
            fresh(tile) = value
            expected(tile) = Array.fill(side * side)(value)
          }
          for (ofPage <- fresh.toSeq.groupBy(_._1.page).values) draw(list, atlas, flat, ofPage)
          for ((from, to) <- pairsOf(expected.keys.toSeq, random)) {
            rectangles.clear()
            for (part <- 0 until 4) {
              val quarter = from.side / 4
              val (x, y) = (random.nextInt(from.side - quarter), random.nextInt(from.side - quarter))
              val (toX, toY) = (quarter * part, quarter * random.nextInt(4))
              rectangles.add(from.x + x, from.y + y, to.x + toX, to.y + toY, quarter, quarter)
              for (row <- 0 until quarter) {
                System.arraycopy(expected(from), (y + row) * from.side + x, expected(to), (toY + row) * to.side + toX, quarter)
              }
            }
            list.copy(atlas.pageOf(from).image.whole, atlas.pageOf(to).image.whole, rectangles)
          }
        }
        for ((page, tiles) <- expected.keys.toSeq.groupBy(_.page)) {
          val seen = depthsOf(atlas.pageOf(tiles.head).image)
          for (tile <- tiles; row <- 0 until tile.side) {
            val first = (tile.y + row) * 2048 + tile.x
            assert(java.util.Arrays.equals(seen, first, first + tile.side, expected(tile), row * tile.side, (row + 1) * tile.side), s"round $round: ${tile.text}, row $row")
          }
        }
      }
      assert(expected.keys.map(_.page).toSet == Set(0, 1, 2))
    }
  }

  /** tiles of one side, those of one page among them, each once */
  private def pairsOf(tiles: Seq[ShadowTile], random: Random): Seq[(ShadowTile, ShadowTile)] = {
    tiles.groupBy(_.side).values.toSeq.flatMap { ofSide =>
      random.shuffle(ofSide).take(8).grouped(2).collect { case Seq(from, to) => (from, to) }
    }
  }

  deviceTest("a tile at each border of a page is drawn to its edge and no further") {
    withScope { scope =>
      val flat = scope(new FlatDepth(glsl))
      for (side <- Seq(64, 256, 1024)) withScope { ofSide =>
        val atlas = ofSide(new ShadowAtlas("test/atlas", pageLimit = 1))
        val tiles = Seq.fill((2048 / side) * (2048 / side))(atlas.take(side))
        val last = 2048 - side
        val drawn = tiles.filter(tile => (tile.x == 0 || tile.x == last) && (tile.y == 0 || tile.y == last))
        assert(drawn.size == 4)
        device.queue.run("test/borders") { list =>
          val pass = atlas.pageOf(tiles.head).cleared
          list.render(pass)(render => flat.draw(render, pass, 1f))
          draw(list, atlas, flat, drawn.map(tile => (tile, 1000 + tile.x + tile.y)))
        }
        val seen = depthsOf(atlas.pageOf(tiles.head).image)
        for (y <- 0 until 2048; x <- 0 until 2048) {
          val tile = drawn.find(tile => x >= tile.x && x < tile.x + side && y >= tile.y && y < tile.y + side)
          val value = if (tile.isEmpty) 65535 else 1000 + tile.get.x + tile.get.y
          if (seen(y * 2048 + x) != value) fail(s"${seen(y * 2048 + x)} at $x, $y and not $value, tiles of $side")
        }
      }
    }
  }

  deviceTest("a pass that keeps draws over what a tile has, one that clears empties the tile alone") {
    withScope { scope =>
      val atlas = scope(new ShadowAtlas("test/atlas", pageLimit = 1))
      val flat = scope(new FlatDepth(glsl))
      val Seq(kept, cleared, other) = Seq.fill(3)(atlas.take(128))
      val page = atlas.pageOf(kept)
      device.queue.run("test/passes") { list =>
        draw(list, atlas, flat, Seq(kept, cleared, other).map((_, 500)))
        for (depth <- Seq(400, 600)) {
          list.render(page.kept, kept.x, kept.y, 64, 128)(render => flat.draw(render, page.kept, depth.toFloat / FlatDepth.steps))
        }
        list.render(page.cleared, cleared.x, cleared.y, cleared.side, cleared.side)(_ => ())
      }
      val seen = depthsOf(page.image)
      def at(tile: ShadowTile, x: Int): Int = seen((tile.y + 100) * 2048 + tile.x + x)
      assert(at(kept, 63) == 600 && at(kept, 64) == 500 && at(cleared, 0) == 0 && at(cleared, 127) == 0 && at(other, 0) == 500)
      assert(page.cleared.targets == ShadowImage.formats && page.kept.targets == ShadowImage.formats)
    }
  }

  deviceTest("pages are made when they are needed, the first one left empty is kept for the next need, and all goes with the atlas") {
    val atlas = new ShadowAtlas("test/atlas", pageLimit = 4)
    try {
      def images: Int = device.lifetimes.live.count(_.label == "test/atlas/page")
      assert(images == 0 && atlas.bytes == 0)
      val tiles = ArrayBuffer.fill(3)(atlas.take(2048))
      val small = atlas.take(64)
      assert(images == 4 && atlas.bytes >= 4 * pageBytes && atlas.bytes < 4.4 * pageBytes)
      assert(!atlas.hasRoom(2048) && atlas.hasRoom(1024))
      intercept[IllegalStateException](atlas.take(2048))

      val kept = atlas.pageOf(tiles(1)).image
      atlas.give(tiles(1))
      assert(images == 4 && !kept.isClosed)
      intercept[IllegalArgumentException](atlas.pageOf(tiles(1)))
      atlas.give(tiles(2))
      atlas.give(tiles(0))
      device.queue.flush().await()
      assert(images == 2 && !kept.isClosed)
      assert(atlas.pageOf(atlas.take(2048)).image eq kept)
      assert(atlas.pageOf(atlas.take(2048)).image ne kept)
      assert(images == 3)
      atlas.give(small)
      assert(images == 3)
    } finally atlas.close()
    assert(atlas.bytes == 0)
  }

  deviceTest("a tile of 4096 is an image of its own in the room of four pages, and one image alone is kept for the next need") {
    withScope { scope =>
      val atlas = scope(new ShadowAtlas("test/atlas", pageLimit = 5))
      val small = atlas.take(64)
      assert(atlas.hasRoom(4096) && atlas.bytes >= 5 * pageBytes)
      val large = atlas.take(4096)
      val image = atlas.pageOf(large)
      assert(image.side == 4096 && !atlas.hasRoom(2048) && atlas.hasRoom(1024))
      atlas.give(large)
      assert(!image.image.isClosed && (atlas.pageOf(atlas.take(4096)) eq image))
      atlas.give(large)
      val page = atlas.take(2048)
      assert(image.image.isClosed && atlas.pageOf(page).side == 2048 && atlas.pageOf(small).side == 2048)
      assert(!atlas.hasRoom(4096) && atlas.mostSide == 4096)
    }
  }
}
