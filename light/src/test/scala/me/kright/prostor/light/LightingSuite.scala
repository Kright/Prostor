package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}
import me.kright.prostor.view.{Camera, DirectionalLight, HdrPicture, HdrTestPixels, TestCameras, Viewpoint}
import me.kright.prostor.light.lamp.LampGrids
import me.kright.prostor.model.*
import me.kright.prostor.scene.{SceneNode, SceneSuite}
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}
import org.scalactic.Tolerance

import java.lang.foreign.Arena
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import scala.util.{Random, Using}

class LightingSuite extends SceneSuite, Tolerance {
  import LitFloor.{above, down, spot, upwards}

  private def withFloor(environment: TestSuns = new TestSuns(ArraySeq.empty), settings: LightSettings = LightSettings(), side: Int = 400, executor: Executor = _.run())
                       (body: Arena ?=> LitFloor => Unit)(using VulkanDevice): Unit = {
    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      Using.resource(new LitFloor(glsl, environment, settings, side, executor))(body)
    }
  }

  private def named(name: String, place: Placement, children: Node*): Node = Node(name, place, ArraySeq.empty, children.to(ArraySeq))

  /** what glows, 1 m by 1 m, 0.2 m high */
  private def lens(floor: LitFloor, name: String, x: Double = 0): MeshPart = {
    floor.box(name, Pga3dPoint(x - 0.5, -0.5, -0.1), Pga3dPoint(x + 0.5, 0.5, 0.1), LinearColor.white)
  }

  deviceTest("a lamp goes with its node, and is lit from another place after a second as at once") {
    withFloor() { floor =>
      val post = floor.add(named("post", Placement.id), above(-5, 0))
      val lamp = floor.lights.add(spot, post)
      floor.frame()
      assert(floor.nits(-5, 0) > 1 && floor.nits(5, 0) == 0)
      val bright = floor.nits(-5, 0)
      floor.scene.move(post, above(5, 0))
      floor.frame()
      assert(floor.nits(-5, 0) == 0 && floor.nits(5, 0) === bright +- 0.01 * bright)
      assert(floor.isMoving(lamp))
      floor.frames(61)
      assert(floor.nits(-5, 0) == 0 && floor.nits(5, 0) === bright +- 0.01 * bright)
      assert(!floor.isMoving(lamp))
    }
  }

  deviceTest("a lamp moves with a node far above its own, by the place that its node has there") {
    withFloor() { floor =>
      val car = floor.add(named("car", Placement.id, named("front", Placement.at(3, 0, 0), named("lamp", down))), Placement.id)
      floor.lights.add(spot, car, "lamp")
      floor.frame()
      assert(floor.nits(3, 0) > 1)
      floor.scene.move(car, Placement.at(-6, 0, 4))
      floor.frame()
      assert(floor.nits(3, 0) == 0 && floor.nits(-3, 4) > 1)
      floor.scene.move(car.node("front"), Placement.id)
      floor.frame()
      assert(floor.nits(-3, 4) == 0 && floor.nits(-6, 4) > 1)
    }
  }

  deviceTest("with a slow executor each lamp that has come is in one grid, whenever it moves and rests, and one that is gone has its row while a grid has it") {
    val random = new Random(3)
    var waiting: Runnable | Null = null
    var held = 0
    withFloor(side = 16, executor = waiting = _) { floor =>
      val posts = ArrayBuffer.tabulate(6)(i => floor.add(named("post", Placement.id), above(2 * i - 5, 0)))
      val lamps = ArrayBuffer.from(posts.map(floor.lights.add(spot, _)))
      var swaps = 0
      for (frame <- 0 until 700) {
        val last = if (lamps.length > 5) lamps(5).first else -1
        if (frame == 500) {
          floor.scene.remove(posts.remove(5))
          lamps.remove(5)
        }
        for (post <- posts if random.nextInt(80) == 0 && (frame < 400 || (post ne posts.last))) floor.scene.move(post, above(random.between(-9.0, 9.0), random.between(-9.0, 9.0)))
        if (waiting != null) {
          held += 1
          if (random.nextInt(8) == 0) {
            waiting.nn.run()
            waiting = null
          }
        }
        val before = floor.lights.frame.still
        floor.frame()
        val (still, moving) = (floor.lights.frame.still, floor.lights.frame.moving)
        if (frame > 0 && (still ne before)) swaps += 1
        if (frame == 500) assert(still.has(last) && !moving.has(last))
        assert(still.end <= floor.lights.rowCount)
        for (lamp <- lamps) assert(still.has(lamp.first) != moving.has(lamp.first), s"frame $frame, $lamp")
      }
      assert(swaps > 15 && held > 100)
    }
  }

  deviceTest("a lamp that is gone and that a grid has yet leaves a precise box") {
    var waiting: Runnable | Null = null
    withFloor(side = 16, executor = waiting = _) { floor =>
      floor.lights.addPreciseBox(floor.add(named("yard", Placement.id), Placement.id), Pga3dAABB(Pga3dPoint(-0.5, 0, -0.5), Pga3dPoint(0.5, 0.5, 0.5)))
      val lamp = floor.lights.add(spot, down)
      floor.frame()
      waiting.nn.run()
      floor.frame()
      val number = lamp.first
      assert(floor.lights.frame.still.has(number) && floor.maps.precise.nn.lamps.count == 1)
      lamp.close()
      floor.frame()
      assert(floor.lights.frame.still.has(number) && floor.maps.precise.nn.lamps.count == 0)
    }
  }

  deviceTest("whatever the executor does, a lamp that stands shines in the frame in which it is lit or added; one of a mass waits for the grid") {
    var waiting: Runnable | Null = null
    withFloor(executor = waiting = _) { floor =>
      val post = floor.add(named("post", Placement.id), above(-5, 0))
      val ofFewCells = spot.copy(reach = 7)
      val lamp = floor.lights.add(ofFewCells, post)
      floor.frame()
      assert(floor.nits(-5, 0) > 1)
      waiting.nn.run()
      floor.frame()
      assert(!floor.isMoving(lamp) && floor.nits(-5, 0) > 1)

      lamp.factor = 0
      for (_ <- 0 until 63) {
        waiting.nn.run()
        floor.frame()
      }
      assert(!floor.lights.frame.still.has(0) && floor.nits(-5, 0) == 0)
      lamp.factor = 1
      floor.frame()
      assert(floor.nits(-5, 0) > 1)

      for (_ <- 0 until 2) {
        waiting.nn.run()
        floor.frame()
      }
      assert(!floor.isMoving(lamp))
      floor.scene.move(post, above(8, -6))
      floor.frame()
      assert(floor.isMoving(lamp) && floor.nits(8, -6) > 1 && floor.nits(-5, 0) == 0)
      floor.scene.move(post, LitFloor.upwards(8, -6))
      floor.frames(5)
      floor.scene.move(post, above(8, -6))
      floor.frame()
      assert(floor.nits(8, -6) > 1)

      val flash = floor.lights.add(spot, above(5, 0))
      floor.frame()
      assert(floor.nits(5, 0) > 1)
      flash.close()
      floor.frame()
      assert(floor.nits(5, 0) == 0)

      val street = floor.add(named("street", Placement.id), Seq.tabulate(LampGrids.mostEarly + 1)(i => above(20 * i, 5))*)
      floor.lights.add(spot, street)
      floor.frame()
      assert(floor.nits(0, 5) == 0)
      val framesOfOldGridAndOfNew = 4
      for (_ <- 0 until framesOfOldGridAndOfNew) {
        waiting.nn.run()
        floor.frame()
      }
      assert(floor.nits(0, 5) > 1)
    }
  }

  deviceTest("a lamp is out while its node or one above is hidden, and gone when it is removed") {
    withFloor() { floor =>
      val post = floor.add(named("post", Placement.id, named("lantern", down)), Placement.id)
      val lantern = post.node("lantern")
      floor.lights.add(spot, lantern)
      for (node <- Seq(post, lantern)) {
        floor.frame()
        assert(floor.nits(0, 0) > 1)
        floor.scene.show(node, isShown = false)
        floor.frame()
        assert(floor.nits(0, 0) == 0)
        floor.scene.show(node)
      }
      floor.frame()
      assert(floor.nits(0, 0) > 1 && floor.lights.count == 1)
      floor.scene.remove(post)
      floor.frame()
      assert(floor.nits(0, 0) == 0 && floor.lights.count == 0 && floor.told.isEmpty)
    }
  }

  deviceTest("a lamp is dimmed, put out, given another colour and removed") {
    withFloor() { floor =>
      val lamp = floor.lights.add(spot, down)
      floor.frame()
      val bright = floor.nits(0, 0)
      lamp.factor = 0.25
      floor.frame()
      assert(floor.nits(0, 0) === bright / 4 +- 0.01 * bright)
      lamp.factor = 0
      floor.frame()
      assert(floor.nits(0, 0) == 0 && floor.lights.frame.still.has(0))
      floor.frames(61)
      assert(!floor.lights.frame.still.has(0) && !floor.lights.frame.moving.has(0))
      lamp.factor = 1
      floor.frame()
      assert(floor.nits(0, 0) === bright +- 0.01 * bright)
      lamp.lamp = spot.copy(color = LampColor.like(1, 0, 0))
      floor.frame()
      assert(floor.nits(0, 0) == 0)
      lamp.lamp = spot
      lamp.close()
      lamp.close()
      floor.frame()
      assert(floor.nits(0, 0) == 0 && floor.lights.count == 0)
      for (factor <- Seq(-1.0, Double.NaN, Double.PositiveInfinity)) intercept[IllegalArgumentException](lamp.factor = factor)
    }
  }

  deviceTest("a lamp without a node is put anywhere, one with a node goes with it alone") {
    withFloor() { floor =>
      val lamp = floor.lights.add(spot, above(-5, 0))
      floor.frames(62)
      lamp.place = above(5, 5)
      floor.frame()
      assert(floor.nits(-5, 0) == 0 && floor.nits(5, 5) > 1)
      val ofNode = floor.lights.add(spot, floor.add(named("post", Placement.id), down))
      intercept[IllegalStateException](ofNode.place = down)
    }
  }

  deviceTest("a node at many places has a lamp at each, moved and dimmed one by one") {
    withFloor() { floor =>
      val posts = floor.add(named("posts", Placement.id), above(-6, 0), above(0, 0), above(6, 0))
      floor.lights.add(spot, above(0, -7))
      val lamps = floor.lights.add(spot, posts)
      floor.frame()
      assert(Seq(-6, 0, 6).forall(floor.nits(_, 0) > 1) && floor.lights.count == 4)
      lamps.dim(stand = 1, 0)
      floor.frame()
      assert(floor.nits(-6, 0) > 1 && floor.nits(0, 0) == 0 && floor.nits(6, 0) > 1)
      lamps.factor = 0
      lamps.dim(stand = 0, 0.5)
      lamps.dim(stand = 1, 1)
      floor.frame()
      assert(Seq(-6, 0, 6).forall(floor.nits(_, 0) == 0))
      lamps.factor = 1
      floor.scene.move(posts, stand = 2, above(6, 7))
      floor.frame()
      assert(floor.nits(-6, 0) > 1 && floor.nits(0, 0) > 1 && floor.nits(6, 0) == 0 && floor.nits(6, 7) > 1)
      assert(floor.isMoving(lamps, stand = 2) && !floor.lights.frame.moving.has(0))
      intercept[IllegalArgumentException](lamps.dim(stand = -1, 1))
      assert(floor.nits(-6, 0) === 0.5 * floor.nits(0, 0) +- 0.02 * floor.nits(0, 0))
      lamps.dim(stand = 7, 0.1)
      assert(Seq(0, 1, 7).map(lamps.factorOf(_)) == Seq(0.5, 1.0, 0.1))
    }
  }

  deviceTest("a lamp waits for the model of its node, and once that has come without such a node it is told and left out") {
    withFloor() { floor =>
      val root = floor.add(named("car.glb", Placement.id), Placement.id)
      root.isAwaited = true
      floor.lights.add(spot, root, "lamp_left")
      floor.lights.add(spot, root, "lamp_lft")
      floor.frame()
      assert(floor.lights.count == 0 && floor.told.isEmpty)
      floor.scene.add(floor.scene.load(new Model(named("body", Placement.id, named("lamp_left", down)), ArraySeq.empty)), Placement.id, under = root)
      root.isAwaited = false
      floor.frames(3)
      assert(floor.nits(0, 0) > 1 && floor.lights.count == 1)
      assert(floor.told.size == 1 && Seq("lamp_lft", "car.glb", "body/lamp_left").forall(floor.told(0).contains) && !floor.told(0).contains("\n"))
    }
  }

  deviceTest("a lamp finds its node again in the model that takes the place of another") {
    withFloor() { floor =>
      val root = floor.add(named("car.glb", Placement.id), Placement.id)
      val model = floor.scene.load(new Model(named("body", Placement.id, named("lamp", down)), ArraySeq.empty))
      val before = floor.scene.add(model, Placement.id, under = root)
      floor.lights.add(spot, root, "lamp")
      floor.frame()
      root.isAwaited = true
      floor.scene.remove(before)
      floor.frame()
      assert(floor.nits(0, 0) == 0 && floor.told.isEmpty)
      floor.scene.add(model, Placement.at(5, 0, 0), under = root)
      floor.frame()
      assert(floor.nits(5, 0) > 1)
      floor.scene.remove(root)
      floor.frame()
      assert(floor.lights.count == 0 && floor.nits(5, 0) == 0)
    }
  }

  deviceTest("a wrong name under what is there is refused at once with the names there are, and nothing is left of it") {
    withFloor() { floor =>
      val car = floor.add(named("car", Placement.id, Node("lamp", down, ArraySeq(lens(floor, "glass")), ArraySeq.empty)), Placement.id)
      assert(intercept[NoSuchElementException](floor.lights.add(spot, car, "lmp")).getMessage.contains("car/lamp"))
      assert(intercept[NoSuchElementException](floor.lights.add(spot, car, "lamp", lens = "bulb")).getMessage.contains("glass"))
      floor.frame()
      assert(floor.lights.count == 0 && floor.nits(0, 0) == 1 && floor.told.isEmpty)
      floor.scene.remove(car)
      intercept[IllegalArgumentException](floor.lights.add(spot, car))
    }
  }

  deviceTest("a body casts no shadow in the light that shines through it, and does in that of others, each of many in its own") {
    withFloor() { floor =>
      val hood = floor.box("hood", Pga3dPoint(-0.4, 2, -0.4), Pga3dPoint(0.4, 2.2, 0.4))
      val cars = floor.add(Node("car", Placement.id, ArraySeq(hood), ArraySeq(named("lamp", down))), Placement.at(-5, 0, 0), Placement.at(5, 0, 0))
      val through = floor.lights.add(spot, cars, "lamp", shinesThrough = cars)
      floor.frame()
      assert(floor.nits(-5, 0.6) > 1 && floor.nits(5, 0.6) > 1)
      through.close()
      floor.lights.add(spot, cars, "lamp")
      floor.frames(12)
      assert(floor.nits(-5, 0.6) == 0 && floor.nits(5, 0.6) == 0 && floor.nits(5, 1.2) > 1)

      val other = floor.add(Node("other", Placement.id, ArraySeq(hood), ArraySeq.empty), Placement.at(0, 0, 5))
      val lamp = floor.lights.add(spot, floor.add(named("post", Placement.id), above(0, 5), above(0.01, 5)), shinesThrough = other)
      floor.frames(12)
      assert(floor.nits(0, 5.6) > 1)
      floor.scene.remove(other)
      floor.frames(12)
      assert(floor.nits(0, 5.6) > 1 && !lamp.isClosed)
    }
  }

  deviceTest("a lamp that casts no shadow shines through all in that very frame, in a precise box too, has no map, and casts again when it is told") {
    withFloor(side = 200) { floor =>
      val hood = floor.add(Node("hood", Placement.id, ArraySeq(floor.box("hood", Pga3dPoint(-0.4, 2, -0.4), Pga3dPoint(0.4, 2.2, 0.4))), ArraySeq.empty), Placement.id)
      val lamp = floor.lights.add(spot, down)
      val box = floor.lights.addPreciseBox(hood, Pga3dAABB(Pga3dPoint(-0.7, -0.2, -0.7), Pga3dPoint(0.7, 0.5, 0.7)))
      for (isBoxed <- Seq(true, false); casts <- Seq(true, false, true)) {
        box.isOn = isBoxed
        lamp.castsShadow = casts
        floor.frame()
        val maps = floor.maps.lamps.nn
        assert((floor.nits(0.55, 0.55) < 0.01) == casts && maps.lamps(lamp.first).side == (if (casts) 256 else 0))
        assert(floor.maps.precise.nn.lamps.count == (if (casts && isBoxed) 1 else 0) && maps.report.withoutMap == 0)
      }
    }
  }

  deviceTest("a lamp has a share of the side of its map, within the bounds of all maps") {
    withFloor(side = 16) { floor =>
      val lamp = floor.lights.add(spot, down)
      // 55 m away: a quarter of what it has near by
      for ((share, side) <- Seq(1.0 -> 256, 2.0 -> 512, 8.0 -> 512, 0.25 -> 64, 0.7 -> 128, 0.05 -> 64, 1.0 -> 256)) {
        lamp.mapScale = share
        floor.frame()
        val map = floor.maps.lamps.nn.lamps(lamp.first)
        assert(map.shown.side == side && map.isDrawn, s"a share of $share")
      }
      assert(intercept[IllegalArgumentException](lamp.mapScale = 0).getMessage.nn.contains("from 1 / 32 to 32") && lamp.mapScale == 1)
    }
  }

  deviceTest("the lens of a node glows by the sum of its lamps, by those that are left, and by its own emission without any") {
    withFloor() { floor =>
      val lamp = floor.add(Node("lamp", Placement.id, ArraySeq(lens(floor, "glass")), ArraySeq.empty), upwards(-3, 0), upwards(3, 0))
      def nits: Seq[Double] = {
        floor.frame()
        Seq(-3.0, 3.0).map(floor.nits(_, 0, y = 1.1))
      }

      assert(nits == Seq(1, 1))
      val low = floor.lights.add(Lamp(Beam.cone(100, 0.5, 1.0)), lamp)
      val high = floor.lights.add(Lamp(Beam.cone(1000, 0.5, 1.0)), lamp)
      val third = floor.lights.add(Lamp(Beam.cone(5000, 0.5, 1.0)), lamp)
      assert(nits.forall(_ === 6100.0 +- 60.0))
      low.factor = 0
      high.dim(stand = 1, 0.5)
      assert(nits(0) === 6000.0 +- 60.0 && nits(1) === 5500.0 +- 60.0)
      high.close()
      low.factor = 1
      assert(nits.forall(_ === 5100.0 +- 60.0))
      low.close()
      assert(nits.forall(_ === 5000.0 +- 60.0))
      third.close()
      assert(nits == Seq(1, 1))
    }
  }

  deviceTest("a lamp has the lens of its material, and another at the node its own") {
    withFloor() { floor =>
      val lamp = floor.add(Node("lamp", Placement.id, ArraySeq(lens(floor, "low", x = -2), lens(floor, "high", x = 2)), ArraySeq.empty), upwards(0, 0))
      val high = floor.lights.add(Lamp(Beam.cone(500, 0.5, 1.0)), lamp, lens = "high")
      floor.lights.add(Lamp(Beam.cone(100, 0.5, 1.0)), lamp, lens = "low")
      floor.frame()
      val seen = Seq(-2.0, 2.0).map(floor.nits(_, 0, y = 1.1)).sorted
      assert(seen(0) === 100.0 +- 2.0 && seen(1) === 500.0 +- 10.0)
      high.close()
      floor.frame()
      val left = Seq(-2.0, 2.0).map(floor.nits(_, 0, y = 1.1)).sorted
      assert(left(0) == 1 && left(1) === 100.0 +- 2.0)
      floor.lights.add(Lamp(Beam.cone(300, 0.5, 1.0)), lamp)
      floor.frame()
      val both = Seq(-2.0, 2.0).map(floor.nits(_, 0, y = 1.1)).sorted
      assert(both(0) === 100.0 +- 2.0 && both(1) === 150.0 +- 3.0)
    }
  }

  deviceTest("nothing is made without a lamp and a sun, and of what one asks for only that") {
    withFloor() { floor =>
      floor.frame()
      assert(floor.maps.sun == null && floor.maps.lamps == null && floor.maps.precise == null && floor.maps.bytes == 0)
      floor.lights.add(spot, down)
      floor.frame()
      assert(floor.maps.sun == null && floor.maps.lamps != null && floor.maps.bytes > 0)
    }
    withFloor(new TestSuns(ArraySeq(TestSuns.sun(Pga3dVector(0, 1, 0))))) { floor =>
      floor.frame()
      assert(floor.maps.sun != null && floor.maps.lamps == null && floor.maps.bytes >= (96L << 20))
    }
  }

  deviceTest("each setting of the shadows is another picture from the next frame on, and what is taken away frees its memory") {
    withFloor(new TestSuns(ArraySeq(TestSuns.sun(Pga3dVector(1, 1, 0), lux = 5)))) { floor =>
      floor.add(Node("roof", Placement.id, ArraySeq(floor.box("roof", Pga3dPoint(-1, 2, -1), Pga3dPoint(1, 2.2, 1))), ArraySeq.empty), Placement.id)
      floor.lights.add(spot.copy(beam = Beam.cone(1000, inner = 0.8, outer = 0.9)), down)

      def settled(change: LightSettings => LightSettings): (ofSun: Double, ofLamp: Double, megabytes: Double) = {
        floor.maps.settings = change(LightSettings())
        floor.frames(12)
        (floor.nits(-2.7, 0), floor.nits(1.3, 0), floor.maps.bytes / 1e6)
      }

      val all = settled(identity)
      val noSun = settled(_.copy(sun = null))
      val noLamps = settled(_.copy(lamps = null))
      val none = settled(_.copy(sun = null, lamps = null))
      assert(noSun.ofSun > all.ofSun + 0.3 && noSun.ofLamp === all.ofLamp +- 0.01)
      assert(noLamps.ofLamp > all.ofLamp + 1 && noLamps.ofSun === all.ofSun +- 0.01)
      assert(none.megabytes == 0 && noSun.megabytes < 20 && noLamps.megabytes > 90 && all.megabytes > noLamps.megabytes)
      assert(settled(_.copy(sun = SunShadows(side = 1024))).megabytes < 0.3 * noLamps.megabytes + noSun.megabytes + 1)
      assert(settled(identity).toList == all.toList)
      floor.lights.add(Lamp(Beam.point(100)), floor.add(Node("lamp", Placement.id, ArraySeq(lens(floor, "lens")), ArraySeq.empty), upwards(-6, 6)))
      val glows = Seq(4.0, 90.0).map { pixels =>
        settled(_.copy(lampPixels = pixels))
        floor.nits(-6.3, 6.3, y = 1.1)
      }
      assert(glows(0) > 90 && glows(1) < 0.5 * glows(0))

      def edge(filter: ShadowFilter): Double = {
        settled(_.withFilter(filter))
        (0 until 40).map(i => floor.nits(1.4 + 0.05 * i, 0)).sliding(2).map(pair => Math.abs(pair(1) - pair(0))).max
      }

      assert(edge(ShadowFilter.Hardware) > edge(ShadowFilter.Tent7))
    }
  }

  deviceTest("a light of the sky weaker than the least casts no shadow from the very frame on in which that is said, and no map is made anew for it, for a stronger light or for the setting") {
    val (day, night) = (TestSuns.sun(Pga3dVector(1, 1, 0), lux = 5), TestSuns.sun(Pga3dVector(1, 1, 0), lux = 0.3))
    val suns = new TestSuns(ArraySeq(night))
    withFloor(suns) { floor =>
      floor.add(Node("roof", Placement.id, ArraySeq(floor.box("roof", Pga3dPoint(-1, 2, -1), Pga3dPoint(1, 2.2, 1))), ArraySeq.empty), Placement.id)

      def shadedBy(leastLux: Double, light: DirectionalLight): (Boolean, Int) = {
        suns.lights = ArraySeq(light)
        floor.maps.settings = LightSettings(sun = SunShadows(leastLux = leastLux))
        floor.frame()
        assert(floor.nits(6, 0) > 0.01)
        (floor.nits(-2.2, 0) < 0.1 * floor.nits(6, 0), floor.maps.sun.nn.light)
      }

      assert(shadedBy(leastLux = 0, night) == (true, 0))
      val (maps, bytes) = (floor.maps.sun, floor.maps.bytes)
      for (_ <- 0 until 2) {
        assert(shadedBy(leastLux = 1, night) == (false, -1))
        assert(shadedBy(leastLux = 1, day) == (true, 0))
        assert(shadedBy(leastLux = 0, night) == (true, 0))
      }
      assert((floor.maps.sun eq maps) && floor.maps.bytes == bytes)
    }
  }

  deviceTest("each kind of maps has a filter and a bias of its own, and the sun a band; they are of that very frame, take no new maps, and by default all is as it was") {
    val start = LightSettings(sun = SunShadows(side = 512, nearest = 60))
    val sun = ArraySeq(TestSuns.sun(Pga3dVector(1, 1, 0), lux = 5))
    val suns = new TestSuns(sun)
    withFloor(suns, settings = start) { floor =>
      val step = floor.add(Node("step", Placement.id, ArraySeq(floor.box("step", Pga3dPoint(-1, 0.1, -1), Pga3dPoint(1, 0.15, 1))), ArraySeq.empty), Placement.id)
      // out of the light of the lamp
      floor.add(Node("far", Placement.id, ArraySeq(floor.box("far", Pga3dPoint(-8, 0.1, -1), Pga3dPoint(-7.5, 0.15, 1))), ArraySeq.empty), Placement.id)
      floor.lights.add(spot.copy(beam = Beam.cone(1000, inner = 0.8, outer = 0.9)), down)
      floor.frames(12)
      val cabin = floor.lights.addPreciseBox(step, Pga3dAABB(Pga3dPoint(0.5, -3, -3), Pga3dPoint(4, 3, 3)))
      floor.frames(12)
      val maps = (floor.maps.sun, floor.maps.lamps, floor.maps.precise)

      /** over an edge of the sun, one of the lamp, and one of the lamp in the box */
      def seen(settings: LightSettings): Seq[Seq[Double]] = {
        floor.maps.settings = settings
        suns.lights = sun
        floor.frame()
        val ofSun = (0 until 12).map(i => floor.nits(-8.05 - 0.05 * i, 0))
        suns.lights = ArraySeq.empty
        floor.frame()
        assert((floor.maps.sun eq maps._1) && (floor.maps.lamps eq maps._2) && (floor.maps.precise eq maps._3))
        Seq(ofSun, (0 until 12).map(i => floor.nits(0, 1.05 + 0.05 * i)), (0 until 12).map(i => floor.nits(1.05 + 0.05 * i, 0)))
      }

      val before = seen(start)
      val (ofSun, lamps, precise) = (start.sun.nn, start.lamps.nn, start.precise.nn)
      val bias = ShadowBias(texels = 100)
      for ((name, settings, changed) <- Seq(
        ("filter of the sun", start.copy(sun = ofSun.copy(filter = ShadowFilter.Hardware)), 0),
        ("bias of the sun", start.copy(sun = ofSun.copy(bias = bias)), 0),
        ("band", start.copy(sun = ofSun.copy(band = 0.5)), 0),
        ("filter of lamps", start.copy(lamps = lamps.copy(filter = ShadowFilter.Hardware)), 1),
        ("bias of lamps", start.copy(lamps = lamps.copy(bias = bias)), 1),
        ("filter of boxes", start.copy(precise = precise.copy(filter = ShadowFilter.Hardware)), 2),
        ("bias of boxes", start.copy(precise = precise.copy(bias = bias)), 2))) {
        val differs = seen(settings).zip(before).map((now, one) => now.zip(one).map((a, b) => Math.abs(a - b)).max)
        info(s"$name: $differs")
        assert((0 until 3).forall(i => if (i == changed) differs(i) > 0.03 else differs(i) == 0), name)
        assert(seen(start) == before)
      }
      assert(cabin.isOn)
    }
  }

  deviceTest("a second view with the origin of the first has its light and shadows for nothing, one with an origin of its own is refused") {
    withFloor(new TestSuns(ArraySeq(TestSuns.sun(Pga3dVector(1, 1, 0), lux = 5)))) { floor =>
      val roof = floor.add(Node("roof", Placement.id, ArraySeq(floor.box("roof", Pga3dPoint(-1, 2, -1), Pga3dPoint(1, 2.2, 1))), ArraySeq.empty), Placement.id)
      floor.lights.add(spot, down)
      floor.lights.addPreciseBox(roof, Pga3dAABB(Pga3dPoint(-1, -3, -1), Pga3dPoint(3, 3, 3)))
      floor.frames(3)
      Using.resource(new HdrPicture("rear", 300, 200)) { small =>
        small.exposure = 10
        val camera = Camera(Pga3dPoint(3.5, 40, 2.5), Pga3dVector(0, -1, 0), up = Pga3dVector(0, 0, 1), Pga3dViewWindow.symmetric(fovY = 0.5, aspect = 1.5))
        val own = Viewpoint(camera, small)
        val rear = own.withOriginOf(floor.viewpoint)

        def draw(list: VulkanCommandList, viewpoint: Viewpoint): Unit = {
          val draws = floor.scene.prepass(list, floor.scene.select(list, viewpoint), small)
          floor.scene.opaque(list, draws, floor.lights.drawn)
          floor.lights.drawFar(list, draws)
          floor.scene.blended(list, draws, floor.lights.drawn)
          small.resolve(list)
        }

        floor.frame(more = draw(_, rear))
        assert(floor.maps.precise.nn.lamps.count == 1)
        val seen = HdrTestPixels.of(small)
        val both = for (x <- Seq.tabulate(20)(0.5 * _ - 4); z <- Seq(-1.3, 0.2, 1.3, 2.5)) yield {
          val at = TestCameras.pictured(camera, Pga3dPoint(x, 0, z))
          (floor.nits(x, z), seen.nits((at.x * small.width).toInt, (at.y * small.height).toInt).g)
        }
        val clear = both.filter((a, b) => Math.abs(a - b) < 0.05 * a + 0.01)
        assert(clear.size > 0.85 * both.size && clear.map(_._1).max > 10 * clear.map(_._1).min + 0.1, both)
        assert(intercept[IllegalArgumentException](floor.frame(more = draw(_, own))).getMessage.nn.contains("withOriginOf"))
      }
    }
  }

  deviceTest("a precise box has finer shadows of the sun while it is on, its node is seen and it is not closed") {
    withFloor(new TestSuns(ArraySeq(TestSuns.sun(Pga3dVector(0, 1, 0))))) { floor =>
      val car = floor.add(Node("car", Placement.id, ArraySeq(floor.box("car", Pga3dPoint(-1, 0, -1), Pga3dPoint(1, 1, 1))), ArraySeq.empty), Placement.id)
      val box = Pga3dAABB(Pga3dPoint(-1, 0, -1), Pga3dPoint(1, 1, 1))
      val cabin = floor.lights.addPreciseBox(car, box)

      def boxes: Int = {
        floor.frame()
        floor.maps.precise.nn.sides.size
      }

      assert(boxes == 1)
      cabin.isOn = false
      assert(boxes == 0)
      cabin.isOn = true
      assert(boxes == 1)
      floor.scene.show(car, isShown = false)
      assert(boxes == 0)
      floor.scene.show(car)
      assert(boxes == 1)
      floor.maps.settings = LightSettings(precise = null)
      floor.frame()
      assert(floor.maps.precise == null)
      floor.maps.settings = LightSettings()
      assert(boxes == 1)
      cabin.close()
      assert(boxes == 0)
      val another = floor.lights.addPreciseBox(car, box)
      assert(boxes == 1 && !another.isClosed)
      assert(intercept[IllegalArgumentException](floor.lights.addPreciseBox(car, Pga3dAABB(Pga3dPoint(1, 1, 1), Pga3dPoint(1, 1, 1)))).getMessage.nn.contains("without a size"))
      floor.scene.remove(car)
      assert(boxes == 0 && another.isClosed)
      assert(intercept[IllegalArgumentException](floor.lights.addPreciseBox(car, box)).getMessage.nn.contains("which is in no scene"))
    }
  }

  deviceTest("a precise box is at each place of its node, for lamps as for the sun, and without a sun too") {
    for (sun <- Seq(1.0, 0.0)) withFloor(new TestSuns(ArraySeq(TestSuns.sun(Pga3dVector(0, 1, 0), lux = sun)))) { floor =>
      val cars = floor.add(Node("car", Placement.id, ArraySeq(floor.box("car", Pga3dPoint(-1, 0, -1), Pga3dPoint(1, 1, 1))), ArraySeq.empty), Placement.at(-3, 0, 0), Placement.at(3, 0, 0))
      floor.lights.addPreciseBox(cars, Pga3dAABB(Pga3dPoint(-1, 0, -1), Pga3dPoint(1, 1, 1)))
      floor.lights.add(Lamp(Beam.point(1000), LampColor.white, reach = 30), above(0, 0))
      floor.frame()
      val boxes = floor.maps.precise.nn
      assert(boxes.sides.size == 2 * sun && boxes.lamps.count == 2)
    }
  }

  deviceTest("a lamp that is out leaves its map and its place in a precise box to one that shines, a second later") {
    withFloor(settings = LightSettings(lamps = LampShadows(megabytes = 8), precise = PreciseShadows(lamps = 1)), side = 16) { floor =>
      val yard = floor.add(named("yard", Placement.id), Placement.id)
      floor.lights.addPreciseBox(yard, Pga3dAABB(Pga3dPoint(-1, 0, -1), Pga3dPoint(1, 1, 1)))
      val lantern = Lamp(Beam.point(1000), LampColor.white, reach = 30)
      val far = floor.lights.add(lantern, above(9, 0, y = 1))
      val near = for (i <- 0 until 400) yield floor.lights.add(lantern, above(0.01 * i, 0, y = 7))

      def farHasMap: Boolean = floor.maps.lamps.nn.lamps(far.first).side > 0
      def inBox: Int = floor.maps.precise.nn.lamps(0).lamp

      floor.frames(3)
      assert(!farHasMap && inBox == near(0).first)
      near.foreach(_.factor = 0)
      floor.frames(61)
      assert(farHasMap && inBox == far.first && floor.maps.lamps.nn.report.withoutMap == 0)
    }
  }

  deviceTest("the map of a precise box is for the lamp that lights it more: dimmed or turned aside it gives way in the same frame") {
    withFloor(settings = LightSettings(lamps = LampShadows(megabytes = 8), precise = PreciseShadows(lamps = 1)), side = 16) { floor =>
      floor.lights.addPreciseBox(floor.add(named("yard", Placement.id), Placement.id), Pga3dAABB(Pga3dPoint(-1, 0, -1), Pga3dPoint(1, 1, 1)))
      // each is stronger towards +x, and the box is there for the left one alone
      val beam = Beam.picture(way => 1000 * (1 + way.x), width = 2.4, height = 2.4)
      val (left, right) = (floor.lights.add(Lamp(beam, LampColor.white, reach = 30), above(-3, 0, y = 7)), floor.lights.add(Lamp(beam, LampColor.white, reach = 30), above(3, 0, y = 7)))
      val quarter = Pga3dRotor.rotation(from = Pga3dVector(1, 0, 0), to = Pga3dVector(0, 1, 0))

      def inBox: Int = {
        floor.frame()
        floor.maps.precise.nn.lamps(0).lamp
      }

      assert(inBox == left.first)
      left.factor = 0.3
      assert(inBox == right.first)
      left.factor = 1
      right.dim(0, 0.3)
      assert(inBox == left.first)
      right.dim(0, 1)
      for (lamp <- Seq(left, right)) lamp.place = Placement(lamp.place.pose.geometric(quarter).geometric(quarter))
      assert(inBox == right.first)
    }
  }

  deviceTest("what does not fit is told once by name with the setting to change, and anew by other settings") {
    withFloor(new TestSuns(ArraySeq(TestSuns.sun(Pga3dVector(0, 1, 0)))), LightSettings(lamps = LampShadows(megabytes = 8), precise = PreciseShadows(boxes = 1))) { floor =>
      val lantern = Lamp(Beam.point(100), LampColor.white, reach = 10)
      val street = floor.add(named("street", Placement.id, named("lantern", Placement.id)), (0 until 500).map(i => Placement.at(0, 5, 3 * i))*)
      floor.lights.add(lantern, street, "lantern")
      floor.frames(3)
      assert(floor.told.size == 1, floor.told)
      val report = floor.maps.lamps.nn.report
      val told = floor.told(0)
      assert(told.startsWith(s"light.lamps.megabytes = 8: ${report.withoutMap} of 500 lamps have no shadows, the farthest is street/lantern, place 499;"))
      assert(told.endsWith(s" ${Math.ceil(report.wanted).toInt} MB would do for all"))
      floor.maps.settings = floor.maps.settings.copy(lamps = LampShadows(megabytes = 16))
      floor.frames(3)
      assert(floor.told.size == 2 && floor.told(1).startsWith("light.lamps.megabytes = 16: "))
      floor.maps.settings = floor.maps.settings.copy(lamps = LampShadows(megabytes = Math.ceil(report.wanted / 8).toInt * 8))
      floor.frames(3)
      assert(floor.told.size == 2)
      val yard = floor.add(named("yard", Placement.id), Placement.id)
      for (_ <- 0 until 3) floor.lights.addPreciseBox(yard, Pga3dAABB(Pga3dPoint(-1, 0, -1), Pga3dPoint(1, 1, 1)))
      floor.frames(3)
      assert(floor.told.size == 3 && floor.told(2).startsWith("light.precise.megabytes = 24, light.precise.boxes = 1: there is no room for 2 of the maps"))
      floor.maps.settings = floor.maps.settings.copy(precise = PreciseShadows(boxes = 2))
      floor.frames(3)
      assert(floor.told.size == 4 && floor.told(3).startsWith("light.precise.megabytes = 24, light.precise.boxes = 2: there is no room for 1 of the maps"))
    }
  }

  deviceTest("whatever comes, goes, moves and is switched, exactly the lamps that should shine are in the grids") {
    withFloor(settings = LightSettings(lamps = null), side = 16) { floor =>
      val random = new Random(7)
      val alive = mutable.LinkedHashMap[PlacedLamp, SceneNode]()

      val place = FlatArray[Placement](1)
      def anywhere(): Placement = above(random.between(-9.0, 9.0), random.between(-9.0, 9.0), y = random.between(2.0, 6.0))

      for (step <- 0 until 400) {
        random.nextInt(9) match {
          case 0 | 1 =>
            val node = floor.add(named("post", Placement.id), Seq.fill(1 + random.nextInt(4))(anywhere())*)
            alive(floor.lights.add(spot.copy(reach = random.between(1.0, 40.0)), node)) = node
          case 2 if alive.size > 6 =>
            val (lamp, node) = alive.toSeq(random.nextInt(alive.size))
            if (random.nextBoolean()) lamp.close() else floor.scene.remove(node)
            alive.remove(lamp)
          case 3 if alive.nonEmpty =>
            val (_, node) = alive.toSeq(random.nextInt(alive.size))
            floor.scene.move(node, stand = random.nextInt(node.standCount), anywhere())
          case 4 if alive.nonEmpty =>
            val (lamp, _) = alive.toSeq(random.nextInt(alive.size))
            lamp.dim(random.nextInt(4), if (random.nextBoolean()) 0 else 1)
          case 5 if alive.nonEmpty =>
            val (_, node) = alive.toSeq(random.nextInt(alive.size))
            floor.scene.show(node, isShown = random.nextBoolean())
          case 6 => floor.frames(random.nextInt(70))
          case 7 if alive.nonEmpty =>
            val (lamp, _) = alive.toSeq(random.nextInt(alive.size))
            lamp.lamp = spot.copy(reach = random.between(1.0, 40.0))
          case _ => ()
        }
        floor.frame()

        val (still, moving) = (floor.lights.frame.still, floor.lights.frame.moving)
        val expected = for ((lamp, node) <- alive.toSeq; stand <- 0 until node.standCount if lamp.factorOf(stand) > 0 && node.isSeen)
          yield {
            node.writeInWorld(place, 0, stand)
            (lamp.first + stand, LampVolume.of(lamp.lamp, place(0).pose))
          }
        for ((number, volume) <- expected) {
          assert(still.has(number) != moving.has(number), s"step $step, $number")
          assert((if (still.has(number)) still else moving).volumes(number) == volume, s"step $step, $number")
        }
        assert(expected.map(_._1).distinct.size == expected.size)
        assert(floor.lights.count <= 40 + 2 * alive.toSeq.map(_._2.standCount).sum)
        if (step % 40 == 39) {
          floor.frames(61)
          val lit = expected.map(_._1).toSet
          assert((0 until floor.lights.count + 10).filter(floor.lights.frame.still.has).toSet == lit && !(0 until 200).exists(moving.has), s"step $step")
        }
      }
    }
  }
}
