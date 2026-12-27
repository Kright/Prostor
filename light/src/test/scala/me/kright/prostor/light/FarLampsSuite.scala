package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.sky.{Heavens, Planet, SkyEnvironment}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import org.scalactic.Tolerance

import scala.collection.immutable.ArraySeq
import scala.util.Random

class FarLampsSuite extends GlslDeviceSuite, Tolerance {
  private val samplesOfPixel = ArraySeq(1, 4)
  private val east = Pga3dPoint(100_000.3, 30, -70_000.8)

  private def camera(fovY: Double, aspect: Double = 1, eye: Pga3dPoint = east): Camera = {
    Camera(eye, Pga3dVector(0.3, 0.1, 1), Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(fovY, aspect))
  }

  /** where the pixel at `x`, `y` from the top left of a picture looks, so many metres away */
  private def seenAt(camera: Camera, picture: HdrPicture, x: Double, y: Double, metres: Double): Pga3dPoint = {
    camera.eye + camera.towards(x / picture.width, y / picture.height).normalizedByNorm * metres
  }

  private def newPicture(width: Int, height: Int, samples: Int, layers: Int = 1, exposure: Double = 1e-3)(using VulkanDevice): HdrPicture = {
    val picture = new HdrPicture("test", width, height, layers, samples)
    picture.exposure = exposure
    picture
  }

  private def nightTest(name: String)(body: VulkanDevice ?=> TestNight => Unit): Unit = deviceTest(name) {
    withScope(scope => body(scope(new TestNight(glsl))))
  }

  nightTest("all pixels of a point together give candela / distance^2 lux, at 1 and 4 samples, at any size of a display, field of view, place in it and distance") { night =>
    val random = new Random(1)
    for (samples <- samplesOfPixel; (width, height, fovY) <- Seq((64, 64, 0.5), (200, 120, 0.5), (200, 120, 1.8), (96, 200, 0.05))) withScope { scope =>
      val picture = scope(newPicture(width, height, samples))
      val eye = camera(fovY, width.toDouble / height)
      for (_ <- 0 until 6) {
        val metres = Math.pow(10, random.between(1.5, 4.0))
        val place = seenAt(eye, picture, random.between(2.0, width - 2.0), random.between(2.0, height - 2.0), metres)
        // some 100 cd/m2 in one pixel
        val candela = 100 * metres * metres * Math.pow(fovY / height, 2)
        val viewpoint = Viewpoint(eye, picture)
        night.draw(viewpoint, picture, ArraySeq(night.row(place, Beam.point(candela))))
        val expected = candela / (metres * metres)
        assert(PictureLux.of(viewpoint, picture).head === expected +- 0.01 * expected, s"$samples samples, $width x $height, $fovY rad, $metres m")
      }
    }
  }

  nightTest("the displays of a cockpit and both eyes of a headset get the same lux of one lamp") { night =>
    withScope { scope =>
      val seat = TestCameras.pose(new Random(3), limit = 1000)
      val cockpit = TestCameras.cockpit(seat, 150, 90)
      val ahead = ArraySeq(Pga3dVector(0.9, 0.1, 0.5), Pga3dVector(0.03, 0.1, 1), Pga3dVector(-0.9, -0.1, 0.5)).map(_.normalizedByNorm * 1000)
      val lamps = ahead.map(way => night.row(cockpit.position + seat.sandwich(way)))
      val picture = scope(newPicture(450, 90, samples = 4))
      night.draw(cockpit, picture, lamps)
      for (lux <- PictureLux.of(cockpit, picture)) assert(lux === 1e-3 +- 1e-5)

      val headset = TestCameras.headset(120, 140)
      val eyes = scope(newPicture(120, 140, samples = 4, layers = 2))
      night.draw(headset, eyes, ArraySeq(night.row(Pga3dPoint(100, 50, -900), Beam.point(1000))))
      for (lux <- PictureLux.of(headset, eyes)) assert(lux === 1000 / (100.0 * 100 + 48.3 * 48.3 + 900 * 900) +- 1.5e-5)
    }
  }

  nightTest("a camera behind the glass of a mirror shows the lamps before the glass and none of those behind it") { night =>
    withScope { scope =>
      val picture = scope(newPicture(64, 64, samples = 4))
      val eye = camera(fovY = 0.5).copy(near = 5)
      val viewpoint = Viewpoint(eye, picture)
      for ((depth, isSeen) <- ArraySeq(0.5 -> false, 4.99 -> false, 5.01 -> true, 100.0 -> true)) {
        night.draw(viewpoint, picture, ArraySeq(night.row(eye.eye + eye.towards(0.4, 0.6) * depth, Beam.point(1000), lens = 1e-6)))
        assert(PictureLux.of(viewpoint, picture).head > 0 == isSeen, s"at $depth m")
      }
    }
  }

  nightTest("a lamp on the seam of two displays gives each its part") { night =>
    withScope { scope =>
      val whole = camera(fovY = 0.6, aspect = 2)
      val (left, right) = (whole.copy(window = whole.window.part(-1, 0, -1, 1)), whole.copy(window = whole.window.part(0, 1, -1, 1)))
      val viewpoint = Viewpoint(east, ArraySeq(ViewGroup(left, 0, 0, 80, 80), ViewGroup(right, 80, 0, 80, 80)))
      val picture = scope(newPicture(160, 80, samples = 1))
      for (part <- Seq(-0.75, -0.25, 0.0, 0.25, 0.75)) {
        night.draw(viewpoint, picture, ArraySeq(night.row(seenAt(whole, picture, 80 + part, 40, metres = 1000))))
        val lux = PictureLux.of(viewpoint, picture)
        assert(lux.sum === 1e-3 +- 1e-5 && lux(1) === 1e-3 * (0.5 + part).max(0).min(1) +- 2e-5, s"$part: $lux")
      }
    }
  }

  nightTest("moved by parts of a pixel a point changes its light by less than 1 %, no pixel by more than its way") { night =>
    withScope { scope =>
      val eye = camera(fovY = 0.8)
      for (samples <- samplesOfPixel) {
        val picture = scope(newPicture(32, 32, samples))
        val viewpoint = Viewpoint(eye, picture)
        val steps = 32
        val seen = for (i <- 0 to 2 * steps) yield {
          night.draw(viewpoint, picture, ArraySeq(night.row(seenAt(eye, picture, 14.3 + i.toDouble / steps, 15.1 + 0.4 * i / steps, metres = 500))))
          val lux = PictureLux.of(viewpoint, picture).head
          assert(lux === 4e-3 +- 2e-5, s"step $i")
          HdrTestPixels.of(picture)
        }
        val all = 4e-3 / PictureLux.solidAngle(viewpoint.groups(0), eye, 15, 15)
        for ((a, b) <- seen.zip(seen.tail); (x, y) <- a.all) {
          assert(Math.abs(a.nits(x, y).g - b.nits(x, y).g) < 1.5 * all / steps, s"$x, $y")
        }
      }
    }
  }

  nightTest("a wall hides a point by the samples it covers: half behind it, a half is left") { night =>
    withScope { scope =>
      val eye = camera(fovY = 0.8)
      for (samples <- samplesOfPixel) {
        val picture = scope(newPicture(64, 64, samples))
        val viewpoint = Viewpoint(eye, picture)
        val lamp = night.row(seenAt(eye, picture, 32, 32, metres = 500))
        /** its lower edge is so many pixels below the lamp */
        def wall(below: Double, metres: Double): Dot = Dot(eye.eye + eye.towards(0.5, (32 + below - 200) / 64) * metres, radius = 400, Dot.gray(0))

        def left(walls: Dot*): Double = {
          night.draw(viewpoint, picture, ArraySeq(lamp), walls.to(ArraySeq))
          PictureLux.of(viewpoint, picture).head / 4e-3
        }

        assert(left(wall(0, metres = 300)) === 0.5 +- 0.01)
        assert(left(wall(-3, metres = 300)) === 1.0 +- 0.01)
        assert(left(wall(3, metres = 300)) == 0)
        assert(left(wall(3, metres = 501)) === 1.0 +- 0.01)
        val falling = (-10 to 10).map(i => left(wall(0.1 * i, metres = 300)))
        assert(falling.zip(falling.tail).forall((a, b) => a >= b - 1e-3), s"$falling")
        if (samples == 4) assert(falling.zip(falling.tail).forall((a, b) => a - b < 0.2) && falling.distinct.size >= 8, s"$falling")
      }
    }
  }

  nightTest("its own lens and what holds it do not hide a point, what is farther before it does") { night =>
    withScope { scope =>
      val eye = camera(fovY = 0.8)
      val picture = scope(newPicture(64, 64, samples = 4))
      val viewpoint = Viewpoint(eye, picture)
      val pixel = 500 * viewpoint.pixelAngle
      val lens = 3 * pixel
      val lamp = night.row(seenAt(eye, picture, 32.4, 32.4, metres = 500), lens = lens)
      def left(before: Double): Double = {
        night.draw(viewpoint, picture, ArraySeq(lamp), ArraySeq(Dot(seenAt(eye, picture, 32.4, 32.4, 500 - before), radius = 20, Dot.gray(0))))
        PictureLux.of(viewpoint, picture).head / 4e-3
      }

      assert(left(before = 0.5 * lens) === 1.0 +- 0.01)
      assert(left(before = 0.95 * (lens + 2 * pixel)) === 1.0 +- 0.01)
      assert(left(before = 1.1 * (lens + 2 * pixel)) == 0)
    }
  }

  nightTest("a beam aimed away gives nothing, one that turns goes to its full light") { night =>
    withScope { scope =>
      val eye = camera(fovY = 0.8)
      val picture = scope(newPicture(64, 64, samples = 1))
      val viewpoint = Viewpoint(eye, picture)
      val place = seenAt(eye, picture, 32, 32, metres = 500)
      val toEye = (eye.eye - place).normalizedByNorm
      val aside = Pga3dVector.crossRightHanded(toEye, Pga3dVector(0, 1, 0)).normalizedByNorm
      val beam = Beam.cone(1000, inner = 0.3, outer = 0.6)
      def lux(angle: Double): Double = {
        val turned = toEye * Math.cos(angle) + aside * Math.sin(angle)
        night.draw(viewpoint, picture, ArraySeq(night.row(place, beam, towards = TestNight.facing(turned))))
        PictureLux.of(viewpoint, picture).head
      }

      assert(lux(0) === 4e-3 +- 4e-5 && lux(0.29) === 4e-3 +- 4e-5)
      val between = lux(0.45)
      assert(between > 1e-3 && between < 3e-3)
      assert(lux(0.61) == 0 && lux(2) == 0 && lux(Math.PI) == 0)
    }
  }

  nightTest("the point gives way to the lens from 4 pixels across to 8, by the numbers a program says, and is not drawn at 0") { night =>
    withScope { scope =>
      val eye = camera(fovY = 0.5)
      val picture = scope(newPicture(64, 64, samples = 1))
      val viewpoint = Viewpoint(eye, picture)
      val place = seenAt(eye, picture, 32, 32, metres = 500)
      val pixel = 500 * Math.sqrt(PictureLux.solidAngle(viewpoint.groups(0), eye, 32, 32))
      def share(across: Double, lampPixels: Double = 4): Double = {
        night.draw(viewpoint, picture, ArraySeq(night.row(place, lens = across * pixel)), lampPixels = lampPixels)
        PictureLux.of(viewpoint, picture).head / 4e-3
      }

      assert(share(0.001) === 1.0 +- 0.01 && share(3.99) === 1.0 +- 0.01)
      assert(share(5) === 0.84375 +- 0.01 && share(6) === 0.5 +- 0.01 && share(7) === 0.15625 +- 0.01)
      assert(share(8.01) == 0 && share(100) == 0)
      assert(share(2, lampPixels = 1) == 0 && share(1.5, lampPixels = 1) === 0.5 +- 0.01)
      assert(share(1, lampPixels = 0) == 0)
      assert(share(0) == 0)
    }
  }

  deviceTest("fog dims a point as it dims a surface there, and adds nothing of its own to it") {
    withScope { scope =>
      val sky = scope(new SkyEnvironment(glsl, Planet.earth.hazy(visibility = 3000)))
      sky.heavens = Heavens(sun = Pga3dVector(0.3, 0.5, 0.2).normalizedByNorm)
      val left = scope(new EnvironmentAsker(glsl, sky, EnvironmentAsker.left))
      val night = scope(new TestNight(glsl, sky))
      val eye = camera(fovY = 0.8, eye = Pga3dPoint(7.3, 12.4, -20.9))
      val picture = scope(newPicture(64, 64, samples = 4))
      val viewpoint = Viewpoint(eye, picture)
      for (metres <- Seq(100.0, 1000.0, 3000.0)) {
        val place = seenAt(eye, picture, 20.2, 28.7, metres)
        val expected = left.ask(ArraySeq(SkyQuestion((place - eye.eye).normalizedByNorm, place = eye.eye - viewpoint.origin, metres = metres.toFloat)), viewpoint.origin).head.y
        // so bright that the light of the day before it does not eat its digits
        night.draw(viewpoint, picture, ArraySeq(night.row(place, Beam.point(3 * metres * metres))))
        assert(expected < 1.0 - metres / 10_000 && PictureLux.of(viewpoint, picture).head / 3 === expected +- 0.01 * expected, s"$metres m")
      }
    }
  }

  nightTest("lamps one behind another, the nearest first, add up, and are added to what is behind them") { night =>
    withScope { scope =>
      val eye = camera(fovY = 0.5)
      for (samples <- samplesOfPixel) {
        val picture = scope(newPicture(64, 64, samples))
        val viewpoint = Viewpoint(eye, picture)
        val behind = ArraySeq(Dot(seenAt(eye, picture, 32, 32, metres = 5000), radius = 400, Dot.gray(5)))
        night.draw(viewpoint, picture, ArraySeq(night.row(eye.eye, Beam.point(0))), behind)
        val before = PictureLux.of(viewpoint, picture).head
        val lamps = ArraySeq.tabulate(4) { i =>
          val metres = 300.0 * (i + 1)
          night.row(seenAt(eye, picture, 32.3, 31.8, metres), Beam.point(0.01 * metres * metres))
        }
        night.draw(viewpoint, picture, lamps, behind)
        assert(before > 0.01 && PictureLux.of(viewpoint, picture).head - before === 0.04 +- 0.0004)
      }
    }
  }

  nightTest("lamps of no light, tiny ones, huge ones, at the eye, behind it, a thousand in one pixel: each picture is of numbers") { night =>
    withScope { scope =>
      val eye = camera(fovY = 0.8)
      for (samples <- samplesOfPixel) {
        val picture = scope(newPicture(32, 32, samples, exposure = 10))
        val viewpoint = Viewpoint(eye, picture)
        def seen(lamps: ArraySeq[LampRow]): HdrTestPixels = {
          night.draw(viewpoint, picture, lamps)
          val pixels = HdrTestPixels.of(picture)
          for ((x, y) <- pixels.all; channel <- 0 until 3) assert(pixels.texel(x, y, channel).isFinite, s"$x, $y")
          pixels
        }

        def brightest(lamps: LampRow*): Double = {
          val pixels = seen(lamps.to(ArraySeq))
          pixels.all.map((x, y) => pixels.texel(x, y, 1)).max
        }

        val far = seenAt(eye, picture, 16.2, 16.3, metres = 300)
        assert(brightest(night.row(far, Beam.point(0))) == 0)
        assert(brightest(night.row(far, Beam.point(1e-30))) == 0)
        val most = brightest(night.row(far, Beam.point(1e30)))
        assert(most > 1000 && most <= 32_000, "there is room to add others")
        assert(brightest(night.row(far, Beam.point(1e4), lens = 1e-12)) > 0)
        assert(brightest(night.row(far, lens = 1e12)) == 0)
        val ways = Seq(0, 1e-9, 1e-3, 0.09, 0.102, 0.11, 1, 1e6, 1e9)
        for (metres <- ways; lens <- Seq(1e-9, 0.1); way <- Seq(1, -1)) {
          val lux = brightest(night.row((eye.eye + eye.forward.normalizedByNorm * (way * metres)), lens = lens))
          assert(way > 0 || lux == 0, s"$metres m behind")
          assert(way < 0 || lens > 1e-9 || metres != 0.102 || lux > 0, "just past the near plane")
        }
        assert(brightest(ArraySeq.fill(1000)(night.row(far, Beam.point(1e30)))*) > 1000)
      }
    }
  }
}
