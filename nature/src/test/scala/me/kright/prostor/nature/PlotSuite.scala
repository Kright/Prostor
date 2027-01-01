package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.model.{LinearColor, Material}
import me.kright.prostor.nature.stone.StonesPlan
import me.kright.prostor.vulkan.VulkanPhysicalDevice

import scala.collection.immutable.ArraySeq
import scala.util.Random

class PlotSuite extends NatureTests {
  private def ring(radius: Double, count: Int): Array[Pga3dPoint] = Array.tabulate(count)(i => Pga3dPoint(radius * Math.cos(2 * Math.PI * i / count), 0, radius * Math.sin(2 * Math.PI * i / count)))

  test("how far the border is: below zero inside, whichever way round, over many sides, and infinity beyond what was asked for") {
    val square = Plot.rectangle(-10, 20, 30, 40)
    assert(square.fromBorder(0, 25) == -5 && square.fromBorder(-13, 16) == 5 && square.fromBorder(50, 30) == 20)
    assert(square.fromBorder(0, 31, within = 5) == Double.NegativeInfinity && square.fromBorder(50, 30, within = 5) == Double.PositiveInfinity && square.fromBorder(0, 21, within = 5) == -1)

    val track = new Plot(ring(100, 720), holes = ArraySeq(ring(80, 720)))
    val back = new Plot(ring(100, 720).reverse, holes = ArraySeq(ring(80, 720).reverse))
    val random = new Random(1)
    for (_ <- 0 until 2000) {
      val (angle, radius) = (random.between(0.0, 6.28), random.between(1.0, 150.0))
      val (x, z) = (radius * Math.cos(angle), radius * Math.sin(angle))
      assert(Math.abs(track.fromBorder(x, z) - (Math.abs(radius - 90) - 10)) < 0.002)
      assert(back.fromBorder(x, z) == track.fromBorder(x, z))
    }
    assertThrows[IllegalArgumentException](new Plot(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(5, 1, 0), Pga3dPoint(5, 2, 0))))
  }

  test("the border of a plot with holes and of a ribbon is as far as the plain formula over all sides says, to the bit, and asked for within some metres the same or infinite") {
    val random = new Random(7)

    def star(x: Double, z: Double, radius: Double, corners: Int): Array[Pga3dPoint] =
      ring(1, corners).map(corner => Pga3dPoint(x + random.between(0.5, 1.0) * radius * corner.x, 0, z + random.between(0.5, 1.0) * radius * corner.z))

    val random100 = ArraySeq.fill(100)(new Plot(star(0, 0, 100, random.between(3, 400)), ArraySeq.fill(random.nextInt(20))(star(random.between(-30.0, 30.0), random.between(-30.0, 30.0), 15, random.between(3, 40)))))
    for (plot <- random100 :+ Ribbon.plot) {
      val corners = plot.rings.toArray.flatten
      for (i <- 0 until 100) {
        val (near, off) = (corners(random.nextInt(corners.length)), ArraySeq(0.0, 3.0, 300.0)(i % 3))
        val (x, z) = (near.x + off * random.between(-1.0, 1.0), near.z + (if (i % 2 == 0) off * random.between(-1.0, 1.0) else 0))
        val far = plainlyFromBorder(plot, x, z)
        assert(plot.fromBorder(x, z).equals(far), s"at $x, $z")
        for (within <- Seq(0.0, 2.0, 100.0)) assert(plot.fromBorder(x, z, within) == (if (Math.abs(far) < within) far else Math.copySign(Double.PositiveInfinity, far)))
      }
    }
  }

  private def plainlyFromBorder(plot: Plot, x: Double, z: Double): Double = {
    var least = Double.PositiveInfinity
    var isInside = false
    for (ring <- plot.rings; i <- ring.indices) {
      val (from, to) = (ring(i), ring((i + 1) % ring.length))
      val (dx, dz, toX, toZ) = (to.x - from.x, to.z - from.z, x - from.x, z - from.z)
      val share = Math.clamp((toX * dx + toZ * dz) / (dx * dx + dz * dz), 0.0, 1.0)
      val (asideX, asideZ) = (toX - share * dx, toZ - share * dz)
      least = Math.min(least, asideX * asideX + asideZ * asideZ)
      if (z < from.z != z < to.z && toX < dx * toZ / dz) isInside = !isInside
    }
    if (isInside) -Math.sqrt(least) else Math.sqrt(least)
  }

  private val hills = Land(Lands.hills(high = 30, seed = 3), cover = (_, _) => 1)

  test("a height of its own is that of the land there, for a wheel and a ray as well, and beside it the land is as ever") {
    val pit = hills.withPlots(new Plot(ring(40, 64), height = (_, _) => -20))
    assert(pit.height(3, 4) == -20 && pit.surface(3, 4) == -20 && pit.floor(3, 0, 4) == -20 && pit.heightAround(3, 4) == hills.height(3, 4) && pit.height(50, 0) == hills.height(50, 0))
    val hit = pit.hit(Pga3dPoint(0, 100, 0), Pga3dVector(0, -1, 0), 1000)
    assert(Math.abs(hit - 120) < 0.01)
    val level = hills.withPlots(new Plot(ring(40, 64)))
    for (i <- 0 until 100) assert(level.height(i, 2 * i) == hills.height(i, 2 * i))
  }

  test("nothing is said to grow in it, and a point tells how far it is") {
    val land = hills.withPlots(Plot.rectangle(0, 0, 200, 100)).withRoads(Road.dirt(Array(Pga3dPoint(-100, 0, 50), Pga3dPoint(100, 0, 50))))
    val point = new LandPoint
    land.at(100, 90, point)
    assert(point.fromPlot == -10 && point.cover == 0)
    land.at(-3, 90, point)
    assert(point.fromPlot == 3)
    land.at(-60, 90, point)
    assert(point.fromPlot == Double.PositiveInfinity && point.cover > 0.9)
    val plants = new WoodsPlan(land, WoodsLook())
    val stones = new StonesPlan(land, StonesLook())
    var beside = 0
    def isOutside(place: Pga3dPoint): Unit = {
      beside += 1
      assert(land.plots(0).fromBorder(place.x, place.z) > 1)
    }
    plants.near(100, 50, radius = 150)(plant => isOutside(plant.place))
    stones.blocks.around(100, 50, 150)(stone => isOutside(stone.place))
    assert(beside > 100)
  }

  /** of 40 x 40 cells: a square, one with a bay, a bent strip that is narrower than a cell of the far windows */
  private val shapes: ArraySeq[(Double, Double) => (Double, Double)] = ArraySeq(
    (u, v) => (120 * u - 60, 120 * v - 60),
    (u, v) => {
      val (a, b) = (2 * u - 1, 2 * v - 1)
      val angle = Math.atan2(b, a)
      val radius = Math.max(Math.abs(a), Math.abs(b)) * 90 * (1 + 0.45 * Math.cos(3 * angle))
      (radius * Math.cos(angle), radius * Math.sin(angle))
    },
    (u, v) => ((150 + 9 * v) * Math.cos(5.6 * u), (150 + 9 * v) * Math.sin(5.6 * u)))

  private def withYard(card: VulkanPhysicalDevice, at: (Double, Double) => (Double, Double))(body: (ProstorApp, Ground, Yard) => Unit): Unit = {
    val yard = new Yard(hills, 40, at)
    withGround(card, hills.withPlots(yard.plot), types = ArraySeq(Yard.yard)) { (app, ground) =>
      val loaded = app.build("yard")(yard.model(Yard.material.copy(baseColor = LinearColor.black)))
      Yard.paint(app, ground, loaded)
      body(app, ground, yard)
    }
  }

  cardTest("between the ground and what the program draws there is no gap, from two metres to five kilometres") { card =>
    for (at <- shapes) withYard(card, at) { (app, ground, yard) =>
      val random = new Random(3)
      val border = yard.plot.outline
      val found = for (i <- 0 until 42) yield {
        val target = border(random.nextInt(border.length))
        val far = ArraySeq(2.0, 6, 25, 100, 400, 1500, 5000)(i % 7)
        val (yaw, pitch) = (random.between(0.0, 6.28), random.between(0.15, 1.4))
        val camera = lookingAt(hills, Pga3dPoint(target.x, hills.height(target.x, target.z), target.z), far, yaw, pitch)
        turn(app, ground, camera)
        turn(app, ground, camera)
        // a card may round one sample away in the midst of the land, without a plot too: nature/DESIGN.md, 3
        def isOfLand(x: Int, y: Int): Boolean = app.pick(x, y).exists(hit => hit.node.name == "ground" && yard.plot.fromBorder(hit.place.x, hit.place.z) > 1 + 0.05 * far)
        val seen = holePlaces(app, firstRow = app.height / 2 - 20).count(place => !isOfLand(place.x, place.y))
        if (seen > 0) info(f"$seen pixels from $far%.0f m, yaw $yaw%.2f, pitch $pitch%.2f, at ${target.x}%.1f, ${target.z}%.1f")
        seen
      }
      assert(found.sum == 0, found)
    }
  }

  private def lookingAt(land: Land, target: Pga3dPoint, far: Double, yaw: Double, pitch: Double): FlyingCamera = {
    val (x, z) = (target.x - far * Math.cos(pitch) * Math.sin(yaw), target.z - far * Math.cos(pitch) * Math.cos(yaw))
    val y = Math.max(target.y + far * Math.sin(pitch), land.height(x, z) + 1)
    new FlyingCamera(Pga3dPoint(x, y, z), yaw, -Math.atan2(y - target.y, Math.hypot(x - target.x, z - target.z)))
  }

  cardTest("a lane between two plots that is narrower than a far cell is land, and closed") { card =>
    val yards = ArraySeq((-63.0, -3.0), (3.0, 63.0)).map((from, to) => new Yard(hills, 40, (u, v) => (from + (to - from) * u, 60 * v)))
    withGround(card, hills.withPlots(yards.map(_.plot)*), types = ArraySeq(Yard.yard)) { (app, ground) =>
      for (yard <- yards) Yard.paint(app, ground, app.build("yard")(yard.model(Yard.material.copy(baseColor = LinearColor.black))))
      for (up <- Seq(5.0, 50.0, 400.0, 1500.0)) {
        for (_ <- 0 until 2) turn(app, ground, new FlyingCamera(Pga3dPoint(0, hills.height(0, 30) + up, 30), pitch = -0.5 * Math.PI))
        assert(holes(app) == 0, s"$up m up")
        val seen = app.pick(app.width / 2, app.height / 2).head
        assert(up > 400 || seen.node.name != "yard" && Math.abs(seen.place.y - hills.height(0, 30)) < 0.02 * up + 0.1, s"$up m up: $seen")
      }
    }
  }

  cardTest("a long road in a plot of its own, whose branches are nearer to each other than a far cell, is seen without a break and without a hole, from 20 metres to five kilometres") { card =>
    withGround(card, Ribbon.land) { (app, ground) =>
      val black = Material("ribbon", baseColor = LinearColor.black, specular = 0)
      app.build("ribbon")(Ribbon.model(black, black))
      val random = new Random(5)
      for (far <- Seq(20.0, 100, 300, 1000, 2500, 5000)) {
        var seen, open = 0
        while (seen < 30) {
          val middle = Ribbon.line.place(random.between(0.0, Ribbon.hairpins)).pose.origin
          val target = middle.copy(y = Ribbon.land.height(middle.x, middle.z))
          val camera = lookingAt(Ribbon.land, target, far, yaw = random.between(-1.0, 1.0), pitch = random.between(0.12, 1.4))
          val met = camera.position + camera.forward * Ribbon.land.hit(camera.position, camera.forward, within = 2 * far)
          if ((met - target).norm < 2) {
            for (_ <- 0 until 2) turn(app, ground, camera, zoom = Math.max(1, far / 100))
            val nearest = app.pick(app.width / 2, app.height / 2).head
            assert(nearest.node.name == "ribbon", s"at $target from $far m, yaw ${camera.yaw}, pitch ${camera.pitch}: $nearest")
            open += Math.max(0, holes(app, firstRow = app.height / 2) - samplesLost(card))
            seen += 1
          }
        }
        assert(open == 0, s"from $far m")
      }
    }
  }

  cardTest("of the ground nothing is over what the program draws") { card =>
    for (at <- shapes) withYard(card, at) { (app, ground, yard) =>
      for (up <- Seq(30.0, 300.0, 3000.0)) {
        val camera = new FlyingCamera(Pga3dPoint(5, 20 + up, 5), pitch = -0.5 * Math.PI)
        for (_ <- 0 until 2) turn(app, ground, camera)
        var inside, outside = 0
        for (x <- 0 until app.width by 40; y <- 0 until app.height by 40; hit <- app.pick(x, y).headOption if hit.pixels == 0) {
          val far = yard.plot.fromBorder(hit.place.x, hit.place.z)
          // a pixel of 3 km is some metres
          if (far < -0.01 * up) {
            inside += 1
            assert(hit.node.name == "yard", s"$far m inside at $up m up")
          } else if (far > 0.01 * up) {
            outside += 1
            assert(hit.node.name != "yard")
          }
        }
        info(s"$up m up: $inside places inside, $outside outside")
      }
    }
  }
}
