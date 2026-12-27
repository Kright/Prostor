package me.kright.prostor.sky

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.sky.TestSky.towards
import me.kright.prostor.sky.TestStars.{leftOf, star}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanDevice, VulkanGlslSuite}
import org.scalactic.Tolerance

import scala.collection.immutable.ArraySeq
import scala.util.Random

class StarPointsSuite extends VulkanGlslSuite, Tolerance {
  private val ground = Pga3dPoint(0, 0, 0)
  private val south = towards(180, 30)

  private def camera(ahead: Pga3dVector = south, fovY: Double = 0.5, aspect: Double = 1): Camera =
    Camera(ground, ahead, Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(fovY, aspect))

  private def newPicture(width: Int = 64, height: Int = 64, samples: Int = 4, exposure: Double = 100)(using VulkanDevice): HdrPicture = {
    val picture = new HdrPicture("test", width, height, samples = samples)
    picture.exposure = exposure
    picture
  }

  private def starTest(name: String)(body: VulkanDevice ?=> TestStars => Unit): Unit = deviceTest(name) {
    withScope(scope => body(scope(new TestStars(glsl))))
  }

  starTest("a star is one pixel, which gives the eye the lux of the star less what the air takes, at 1 and 4 samples, at any size of a display and place in it, if it does not flow") { night =>
    night.points.starsFlow = false
    val random = new Random(1)
    for (samples <- ArraySeq(1, 4); (width, height, fovY) <- ArraySeq((64, 64, 0.5), (200, 120, 1.8), (96, 200, 0.05))) withScope { scope =>
      val picture = scope(newPicture(width, height, samples))
      val eye = camera(fovY = fovY, aspect = width.toDouble / height)
      val viewpoint = Viewpoint(eye, picture)
      for (_ <- 0 until 6) {
        val (x, y) = (random.between(1, width - 1), random.between(1, height / 2))
        val towards = eye.towards((x + random.nextDouble()) / width, (y + random.nextDouble()) / height).normalizedByNorm
        night.show(star(towards, lux = 1e-6))
        night.draw(viewpoint, picture)
        val expected = 1e-6 * leftOf(towards)
        assert(PictureLux.of(viewpoint, picture).head === expected +- 0.03 * expected, s"$samples samples, $width x $height, $towards")
        val pixels = HdrTestPixels.of(picture)
        assert(pixels.all.forall(p => pixels.nits(p.x, p.y).g > 0 == (p.x == x && p.y == y)))
      }
    }
  }

  starTest("a view from afar has no stars") { night =>
    withScope { scope =>
      val picture = scope(newPicture())
      val near = Viewpoint(camera(), picture)
      night.show(star(south, lux = 1e-6))
      for ((viewpoint, isSeen) <- ArraySeq(near -> true, near.fromAfar(10) -> false)) {
        night.draw(viewpoint, picture)
        assert((PictureLux.of(viewpoint, picture).head > 0) == isSeen)
      }
    }
  }

  starTest("a star that flows gives four pixels their shares by its place, one if it stands on the middle, and the same lux anywhere") { night =>
    val random = new Random(2)
    for (samples <- ArraySeq(1, 4)) withScope { scope =>
      val picture = scope(newPicture(samples = samples))
      val viewpoint = Viewpoint(camera(), picture)
      for ((dx, dy) <- ArraySeq((0.0, 0.0), (0.5, 0.0), (0.5, 0.5)) ++ ArraySeq.fill(6)((random.nextDouble(), random.nextDouble()))) {
        val (x, y) = (random.between(4, 59), random.between(4, 59))
        val towards = camera().towards((x + 0.5 + dx) / 64, (y + 0.5 + dy) / 64).normalizedByNorm
        night.show(star(towards, lux = 1e-6))
        night.draw(viewpoint, picture)
        val lux = PictureLux.of(viewpoint, picture).head
        assert(lux === 1e-6 * leftOf(towards) +- 0.01e-6, s"$samples samples, $dx, $dy")
        val pixels = HdrTestPixels.of(picture)
        val sum = pixels.all.map(p => pixels.nits(p.x, p.y).g).sum
        for (p <- pixels.all) {
          val share = Math.max(1 - Math.abs(p.x - x - dx), 0) * Math.max(1 - Math.abs(p.y - y - dy), 0)
          assert(pixels.nits(p.x, p.y).g / sum === share +- 0.004, s"$samples samples, $dx, $dy, pixel ${p.x - x}, ${p.y - y}")
        }
      }
    }
  }

  starTest("as the camera turns by a tenth of a pixel, no pixel of a star that flows changes by more than a tenth of its light, and one that does not flow jumps") { night =>
    withScope { scope =>
      val picture = scope(newPicture())
      night.show(star(south, lux = 1e-6))
      val pixelAngle = 2 * Math.tan(0.25) / 64
      def mostChange(flows: Boolean): Double = {
        night.points.starsFlow = flows
        val seen = ArraySeq.tabulate(25) { i =>
          val turn = i * 0.1 * pixelAngle
          night.draw(Viewpoint(camera(towards(180, 30 + Math.toDegrees(turn)) + Pga3dVector(0.3 * turn, 0, 0)), picture), picture)
          val pixels = HdrTestPixels.of(picture)
          pixels.all.map(p => pixels.nits(p.x, p.y).g)
        }
        val whole = seen.head.sum
        seen.zip(seen.drop(1)).map((before, after) => before.zip(after).map((a, b) => Math.abs(a - b)).max).max / whole
      }

      val (flowing, jumping) = (mostChange(true), mostChange(false))
      assert(flowing < 0.14 && jumping > 0.95, s"$flowing, $jumping")
    }
  }

  starTest("a star goes from one display to the next with the same light, and out of the picture evenly") { night =>
    withScope { scope =>
      val fovX = 0.7
      val cockpit = Viewpoint(ground, ArraySeq(-0.5, 0.5).zipWithIndex.map((aside, i) =>
        ViewGroup(camera(Pga3dVector(Math.sin(aside * fovX), 0, Math.cos(aside * fovX)), fovY = 0.7), x = 90 * i, y = 0, width = 90, height = 90)))
      val picture = scope(newPicture(180, 90))
      val pixelAngle = 2 * Math.tan(0.35) / 90 * Math.cos(0.35) * Math.cos(0.35)
      def lux(azimuth: Double): ArraySeq[Double] = {
        night.show(star(Pga3dVector(Math.sin(azimuth), 0.05, Math.cos(azimuth)), lux = 1e-6))
        night.draw(cockpit, picture)
        PictureLux.of(cockpit, picture)
      }

      val inside = lux(0.2).sum
      val across = ArraySeq.tabulate(41)(i => lux((i - 20) * 0.1 * pixelAngle))
      for (both <- across) assert(both.sum === inside +- 0.03 * inside, across)
      assert(across.head(1) == 0 && across.last(0) == 0 && across(20)(0) === across(20)(1) +- 0.02 * inside)
      val out = ArraySeq.tabulate(41)(i => lux(fovX + (i - 20) * 0.1 * pixelAngle).sum)
      for ((before, after) <- out.zip(out.drop(1))) assert(after < before + 0.02 * inside && before - after < 0.13 * inside, out)
      assert(out.head > 0.97 * inside && out.last == 0)
    }
  }

  starTest("at the edge of a wall the pixels of a star that are not behind it keep their shares") { night =>
    withScope { scope =>
      val picture = scope(newPicture(samples = 1))
      val viewpoint = Viewpoint(camera(), picture)
      night.show(star(camera().towards(32.2 / 64, 32.0 / 64), lux = 1e-6))
      def drawn(walls: Dot*): HdrTestPixels = {
        night.draw(viewpoint, picture, walls.to(ArraySeq))
        HdrTestPixels.of(picture)
      }

      val open = drawn()
      // the lower edge of a triangle, between two rows
      val atEdge = drawn(Dot(ground + camera().towards(32.0 / 64, 22.0 / 64) * 5000, radius = 20, Dot.gray(0)))
      val lit = open.all.filter(p => open.nits(p.x, p.y).g > 0)
      val left = lit.filter(p => atEdge.nits(p.x, p.y).g > 0)
      assert(lit.size == 4 && left.map(_.y) == Seq(32, 32))
      for (p <- left) assert(atEdge.nits(p.x, p.y).g == open.nits(p.x, p.y).g)
    }
  }

  starTest("each display of a cockpit shows its star with the same light, and a turn of the equator turns them") { night =>
    withScope { scope =>
      val cockpit = Viewpoint(ground, ArraySeq(-0.8, 0.0, 0.8).zipWithIndex.map((aside, i) =>
        ViewGroup(camera(Pga3dVector(Math.sin(aside), 0.5, Math.cos(aside)), fovY = 0.7), x = 90 * i, y = 0, width = 90, height = 90)))
      val picture = scope(newPicture(270, 90))
      val turn = Pga3dRotor.rotation(Pga3dVector(0, 1, 0), Pga3dVector(0.6, 0, 0.8))
      val seen = ArraySeq(-0.9, 0.1, 0.85).map(aside => Pga3dVector(Math.sin(aside), 0.5, Math.cos(aside)).normalizedByNorm)
      night.test.sky.heavens = TestStars.night.copy(fromEquator = turn)
      night.show(seen.map(towards => star(turn.reverse.sandwich(towards), lux = 1e-6))*)
      night.draw(cockpit, picture)
      val expected = 1e-6 * leftOf(seen.head)
      for (lux <- PictureLux.of(cockpit, picture)) assert(lux === expected +- 0.015 * expected)
    }
  }

  starTest("a wall, the horizon and the moon hide a star, and beside them it is seen") { night =>
    withScope { scope =>
      val picture = scope(newPicture())
      def lux(towards: Pga3dVector, walls: Dot*): Double = {
        val viewpoint = Viewpoint(camera(towards), picture)
        night.show(star(towards, lux = 1e-6))
        night.draw(viewpoint, picture, walls.to(ArraySeq))
        PictureLux.of(viewpoint, picture).head
      }

      assert(lux(south) > 5e-7)
      assert(lux(south, Dot(ground + south * 5000, radius = 5, Dot.gray(0))) == 0)
      assert(lux(towards(180, 0.1)) > 0 && lux(towards(180, -0.1)) == 0)
      night.test.sky.moon = towards(180, 30.2)
      assert(lux(south) == 0)
      night.test.sky.moon = towards(180, 30.3)
      assert(lux(south) > 5e-7)
    }
  }

  starTest("the air lifts a star where it lifts the moon, and one that stands a little under the horizon is seen") { night =>
    withScope { scope =>
      val picture = scope(newPicture())
      val sky = night.test.sky
      night.points.starsFlow = false
      sky.planet = Planet.earth
      def places(standing: Double): ArraySeq[(x: Int, y: Int)] = {
        val viewpoint = Viewpoint(camera(towards(180, 1), fovY = 0.1), picture)
        night.show(star(towards(180, standing), lux = 1e-6))
        night.draw(viewpoint, picture)
        val pixels = HdrTestPixels.of(picture)
        pixels.all.filter(p => pixels.nits(p.x, p.y).g > 0).map(p => (x = p.x, y = p.y)).to(ArraySeq)
      }

      for (standing <- ArraySeq(2.0, 0.5, -0.4)) {
        val seen = AirBend(Planet.earth, height = 0.5).seen(towards(180, standing))
        val degreesOfPixel = Math.toDegrees(2 * Math.tan(0.05)) / 64
        val row = 32 - (Math.toDegrees(Math.asin(seen.y)) - 1) / degreesOfPixel
        val Seq(place) = places(standing): @unchecked
        assert(Math.abs(place.y + 0.5 - row) < 0.6, s"$standing degrees: $place, by the formula $row")
      }
      assert(places(-0.7).isEmpty)
      sky.moon = towards(180, 0.5)
      assert(places(0.5).isEmpty && places(0.9).size == 1)
    }
  }

  starTest("stars twinkle by the setting as their seconds go, planets a quarter of that, and at 0 nothing changes") { night =>
    withScope { scope =>
      val picture = scope(newPicture(32, 32, samples = 1))
      val sky = night.test.sky
      sky.planet = Planet.earth
      val low = AirBend(Planet.earth, height = 0.5).seen(towards(180, 12))
      val viewpoint = Viewpoint(camera(low, fovY = 0.1), picture)
      def lux(moments: Int): ArraySeq[Double] = ArraySeq.tabulate(moments) { i =>
        night.points.twinkleSeconds = 1000 + 0.37 * i
        night.draw(viewpoint, picture)
        PictureLux.of(viewpoint, picture).head
      }
      def swing(values: ArraySeq[Double]): Double = {
        val mean = values.sum / values.size
        Math.sqrt(values.map(x => (x / mean - 1) * (x / mean - 1)).sum / values.size)
      }

      night.show(star(towards(180, 12), lux = 1e-6))
      night.points.twinkle = 0
      val still = lux(3)
      assert(still.distinct.size == 1)
      night.points.twinkle = 1
      val twinkling = lux(200)
      assert(swing(twinkling) === 0.35 +- 0.08 && twinkling.sum / 200 === still.head +- 0.08 * still.head)
      night.points.twinkle = 2
      assert(swing(lux(200)) > 1.6 * swing(twinkling))

      night.points.twinkle = 1
      night.show()
      sky.heavens = TestStars.night.copy(planets = ArraySeq(star(towards(180, 12), lux = 1e-6)))
      assert(swing(lux(200)) === 0.09 +- 0.02)
    }
  }

  starTest("planets are drawn without any star, and a star is gone with those that were given") { night =>
    withScope { scope =>
      val picture = scope(newPicture())
      val viewpoint = Viewpoint(camera(), picture)
      def lux(): Double = {
        night.draw(viewpoint, picture)
        PictureLux.of(viewpoint, picture).head
      }

      assert(lux() == 0)
      night.test.sky.heavens = TestStars.night.copy(planets = ArraySeq(star(south, lux = 1e-5)))
      val ofPlanet = lux()
      assert(ofPlanet === 1e-5 * leftOf(south) +- 2e-7)
      night.show(star(camera().towards(0.3, 0.3), lux = 1e-5))
      assert(lux() > 1.8 * ofPlanet)
      night.show()
      assert(lux() == ofPlanet)
    }
  }

  starTest("an exposure draws only the stars that it can show, the brightest whatever the order they come in") { night =>
    night.points.starsFlow = false
    withScope { scope =>
      val picture = scope(newPicture())
      val viewpoint = Viewpoint(camera(), picture)
      def countAt(exposure: Double): Int = {
        picture.exposure = exposure
        night.draw(viewpoint, picture)
        val pixels = HdrTestPixels.of(picture)
        pixels.all.count(p => pixels.nits(p.x, p.y).g > 0)
      }

      // a pixel is 6e-5 of a steradian
      night.show(ArraySeq(3, 0, 4, 1, 2).map(i => star(camera().towards(0.1 + 0.2 * i, 0.5), lux = 1e-6 * Math.pow(10, -i)))*)
      assert(countAt(1000) == 5)
      val counts = ArraySeq(1.0, 1e-1, 1e-2, 1e-3, 1e-5).map(countAt)
      assert(counts == counts.sorted.reverse && counts.distinct.size > 3 && counts.last == 0, counts)
    }
  }

  starTest("the light of the stars that are drawn is no more in the glow of the night, as far as the air lets it through, and stays in the light on the ground") { night =>
    val directions = ArraySeq(towards(180, 90), south, towards(20, 5))
    def seen(): ArraySeq[Double] = night.test.radiance(directions, withDiscs = true).map(_.y)

    val (before, onGround) = (seen(), night.test.lux().sky)
    night.show(star(south, lux = 3e-4), star(towards(0, 50), lux = 2e-4))
    val mean = 5e-4 / (4 * Math.PI)
    for (((was, is), direction) <- before.zip(seen()).zip(directions)) assert(was - is === mean * leftOf(direction) +- 0.03 * mean, direction)
    assert(night.test.lux().sky == onGround)

    night.test.sky.sun = towards(90, 20)
    val byDay = seen()
    night.show()
    assert(seen() == byDay)
  }

  deviceTest("clouds take the stars behind them") {
    withScope { scope =>
      val night = scope(new TestStars(glsl, Clouds.none))
      val picture = scope(newPicture())
      val viewpoint = Viewpoint(camera(), picture)
      night.show(star(south, lux = 1e-6))
      def lux(clouds: Clouds): Double = {
        night.test.show(clouds)
        night.draw(viewpoint, picture)
        PictureLux.of(viewpoint, picture).head
      }

      val clear = lux(Clouds.none)
      assert(clear === 1e-6 * leftOf(south) +- 2e-8)
      assert(lux(Clouds(cover = 1)) < 0.02 * clear)
    }
  }
}
