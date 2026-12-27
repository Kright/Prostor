package me.kright.prostor.light

import me.kright.prostor.view.GlslDeviceSuite
import me.kright.prostor.light.shadow.{LampColumns, LampSizes, LampTiles, MappedLamp, ShadowAtlas}
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

/** places for maps, without a scene */
class LampTilesSuite extends GlslDeviceSuite {
  private def cosineOf(number: Int): Double = if (number % 3 == 0) -1 else if (number % 3 == 1) 0.8 else 0.4

  deviceTest("while a viewer drives through a town, with maps in most of the room there is, no lamp goes dark and each gets its size in the end") {
    withScope { scope =>
      for (megabytes <- ArraySeq(16, 24, 32, 40, 48, 64)) {
        val settings = LampShadows(megabytes)
        val report = new LampMapsReport
        val sizes = new LampSizes(settings, report)
        val tiles = new LampTiles(scope(new ShadowAtlas("test", settings.pages)))
        val random = new Random(1)
        val places = ArraySeq.fill(600)((random.between(-300.0, 300.0), random.between(-300.0, 300.0)))
        val lamps = ArrayBuffer.tabulate(places.size)(new MappedLamp(_, sizes.lamps))
        sizes.lamps.reserve(places.size)
        var smaller, most, driven = 0
        var eye = 0.0
        for (frame <- 0 until 1500) {
          if (frame < 1450) eye = 250 * Math.sin(frame * 0.01)
          sizes.begin()
          for (lamp <- lamps) {
            lamp.isPlanned = false
            if (lamp.fading > 0) {
              lamp.fading -= 1
              if (lamp.fading == 0) tiles.endFading(lamp)
            }
            val (x, z) = places(lamp.number)
            sizes.want(lamp.number, Math.hypot(x - eye, z), cosineOf(lamp.number))
          }
          sizes.fit(tiles.atlas.tiles.texels)(lamp => if (sizes.lamps.side(lamp) == 0) tiles.release(lamps(lamp)))
          def place(lamp: MappedLamp, side: Int): Unit = if (tiles.place(lamp, side, views = 200)) {
            lamp.isDrawn = true
            lamp.isAnew = false
            lamp.isPlanned = true
          }
          for (lamp <- lamps.filter(lamp => lamp.side > 0 && !lamp.isInPlace).sortBy(-_.urgency)) {
            if (!lamp.isPlanned && !lamp.isInPlace) place(lamp, lamp.side)
            driven += tiles.displaced.size
            while (tiles.displaced.nonEmpty) {
              val other = tiles.nextDisplaced()
              place(other, Math.min(other.side, other.shown.side))
            }
          }
          assert(lamps.forall(lamp => lamp.side == 0 || lamp.isDrawn), s"frame $frame")
          smaller += lamps.count(lamp => lamp.side > 0 && !lamp.isInPlace)
          most = Math.max(most, lamps.count(lamp => lamp.side > 0 && !lamp.isInPlace))
        }
        info(s"$megabytes MB: ${report.smaller} smaller than wanted, ${smaller / 1500.0} a frame without their size, $most at most, $driven driven out, ${tiles.atlas.tiles.takenTexels * 100 / settings.texels} % taken")
        assert(lamps.forall(lamp => lamp.side == 0 || lamp.isInPlace))
        assert(lamps.map(lamp => lamp.shown.texels).sum == tiles.atlas.tiles.takenTexels)
      }
    }
  }

  /** a lamp of that side, if there is a place */
  private def placed(tiles: LampTiles, side: Int, faces: Int = 1, views: Int = 256): Option[MappedLamp] = {
    val columns = new LampColumns
    columns.faces(0) = faces
    val lamp = new MappedLamp(number = 0, columns)
    lamp.isPlanned = tiles.place(lamp, side, views)
    lamp.isDrawn = lamp.isPlanned
    Option.when(lamp.isPlanned)(lamp)
  }

  deviceTest("a map without a place drives smaller ones out, but none that this frame draws, and the largest are placed first") {
    withScope { scope =>
      val tiles = new LampTiles(scope(new ShadowAtlas("test", pageLimit = 1)))
      val large = ArraySeq.fill(3)(placed(tiles, 1024).get)
      val small = ArraySeq(512, 512, 512, 256, 256, 256, 256).map(placed(tiles, _).get)
      assert(placed(tiles, 1024).isEmpty)
      (large ++ small).foreach(_.isPlanned = false)
      assert(placed(tiles, 1024, views = 4).isEmpty && tiles.displaced.isEmpty && small.forall(_.isDrawn))
      val last = placed(tiles, 1024, views = 8).get
      assert(last.shown.side == 1024 && tiles.displaced.size == 7 && small.forall(tiles.displaced.contains) && !small.exists(_.isDrawn) && large.forall(_.isDrawn))
      assert(tiles.atlas.tiles.takenTexels == 4 * 1024 * 1024)
      assert(small.map(_ => tiles.nextDisplaced().shown.side) == ArraySeq(512, 512, 512, 256, 256, 256, 256) && tiles.displaced.isEmpty)
    }
  }

  deviceTest("six faces that find no place drive out no more than may be drawn again, and never one another") {
    for ((views, side) <- ArraySeq(30 -> 256, 29 -> 128)) withScope { scope =>
      val tiles = new LampTiles(scope(new ShadowAtlas("test", pageLimit = 1)))
      val small = ArraySeq.fill(256)(placed(tiles, 128).get)
      small.foreach(_.isPlanned = false)
      val lamp = placed(tiles, 256, faces = 6, views).get
      assert(lamp.shown.side == side && lamp.shown.faces == 6 && tiles.displacedFaces + 6 <= views, s"$views views")
      assert(tiles.atlas.tiles.takenTexels == lamp.shown.texels + small.filter(_.isDrawn).map(_.shown.texels).sum)
    }
  }
}
