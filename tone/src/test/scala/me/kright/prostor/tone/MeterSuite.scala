package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.tone.PaintedPictures.{grey, paint}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class MeterSuite extends VulkanGlslSuite {
  private val width = 320
  private val height = 200
  private val camera = Camera(Pga3dMotor.id, fovY = 0.8, aspect = 1.6)
  private val viewpoint = Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, 0, 0, width, height)))

  /** measures at once whatever is painted, in cd/m² */
  private def measuring(scope: CloseableScope, viewpoint: Viewpoint = viewpoint)(using VulkanDevice): (Double, (Int, Int) => Seq[Double]) => Double = {
    val meter = scope(new Meter(glsl, inFlight = 1))
    val size = (viewpoint.groups.map(group => group.x + group.width).max, viewpoint.groups.map(_.height).max)
    val picture = scope(new HdrPicture("test", size(0), size(1), samples = 1))
    (exposure, nits) => {
      picture.exposure = exposure
      paint(picture)((x, y) => nits(x, y).map(it => Math.min(it * exposure, 65504 * 64.0)))
      device.queue.run("test/meter")(meter.measure(_, viewpoint, picture)).await()
      meter.poll()
    }
  }

  deviceTest("an even light is read as it is, at any exposure, from a moonless night to snow at noon") {
    withScope { scope =>
      val measure = measuring(scope)
      for (nits <- Seq(1e-5, 8e-4, 0.026, 3.4, 400.0, 8000.0, 1e5); shownAs <- Seq(0.18, 0.011, 3.0)) {
        val read = measure(shownAs / nits, (_, _) => grey(nits))
        assert(Math.abs(read / nits - 1) < 0.005, s"$nits shown as $shownAs: $read")
      }
    }
  }

  deviceTest("the spread is 0 for an even view and what is between the dark and the bright tenth for another, at any exposure; forgotten with the measure") {
    withScope { scope =>
      val meter = scope(new Meter(glsl, inFlight = 1))
      val picture = scope(new HdrPicture("test", width, height, samples = 1))
      def spread(exposure: Double)(nits: Int => Double): Double = {
        picture.exposure = exposure
        paint(picture)((_, y) => grey(nits(y) * exposure))
        device.queue.run("test/meter")(meter.measure(_, viewpoint, picture)).await()
        meter.poll()
        meter.spread
      }
      assert(meter.spread == Double.PositiveInfinity)
      for (exposure <- Seq(1e-5, 1e-3)) {
        assert(Math.abs(spread(exposure)(_ => 500)) < 0.1)
        assert(Math.abs(spread(exposure)(y => if (y < height / 2) 4000 else 500) - 3) < 0.1)
      }
      meter.forget()
      assert(meter.spread == Double.PositiveInfinity)
    }
  }

  deviceTest("an even view reads the same by any bias to the bright; one that is half dark and half bright goes from the mean of the logarithm to the plain one") {
    withScope { scope =>
      val meter = scope(new Meter(glsl, inFlight = 1))
      val picture = scope(new HdrPicture("test", width, height, samples = 1))
      picture.exposure = 1e-3
      def read(brightBias: Double)(nits: Int => Double): Double = {
        meter.brightBias = brightBias
        paint(picture)((_, y) => grey(nits(y) * picture.exposure))
        device.queue.run("test/meter")(meter.measure(_, viewpoint, picture)).await()
        meter.poll()
      }
      for (brightBias <- Seq(0.0, 0.3, 1.0)) assert(Math.abs(read(brightBias)(_ => 500) / 500 - 1) < 0.005)
      def ofHalves(brightBias: Double): Double = read(brightBias)(y => if (y < height / 2) 4000 else 40)
      for ((brightBias, mean) <- Seq(0.0 -> 400.0, 0.5 -> 1210.0, 1.0 -> 2020.0)) assert(Math.abs(ofHalves(brightBias) / mean - 1) < 0.01, brightBias)

      for (wrong <- Seq(-0.1, 1.01, Double.NaN)) assert(intercept[IllegalArgumentException](meter.brightBias = wrong).getMessage.nn.contains(s"brightBias is from 0 to 1, not $wrong"))
      assert(meter.brightBias == 1)
    }
  }

  deviceTest("the last measure is told at once to who waits for it; what is forgotten is told by nobody") {
    withScope { scope =>
      val meter = scope(new Meter(glsl))
      val picture = scope(new HdrPicture("test", width, height, samples = 1))

      def measure(nits: Double): Unit = {
        paint(picture)((_, _) => grey(nits * picture.exposure))
        device.queue.run("test/meter")(meter.measure(_, viewpoint, picture)).await()
      }
      def isNear(seen: Double, nits: Double): Boolean = Math.abs(seen / nits - 1) < 0.005

      assert(meter.await() == 0)
      measure(400)
      assert(meter.poll() == 0 && isNear(meter.await(), 400))
      measure(100)
      assert(isNear(meter.poll(), 400) && isNear(meter.await(), 100))

      meter.forget()
      assert(meter.await() == 0 && meter.poll() == 0)
      measure(30)
      assert(meter.poll() == 0 && isNear(meter.await(), 30))
      meter.forget()
      measure(20)
      assert(meter.poll() == 0)
      measure(10)
      assert(isNear(meter.poll(), 20))
    }
  }

  deviceTest("a grey card that an eye is used to is shown as the tone asked for, from noon to the moon") {
    withScope { scope =>
      val meter = scope(new Meter(glsl, inFlight = 1))
      val picture = scope(new HdrPicture("test", width, height, samples = 1))
      val shown = PaintedPictures.shownOf(scope, picture)
      val tone = scope(new EyeTone(glsl))
      val eye = new EyeAdaptation
      eye.slowWithin = 0
      for (nits <- Seq(20_000.0, 8000.0, 400.0, 3.4, 0.3, 0.015, 8e-4)) {
        for (_ <- 0 until 40) {
          paint(picture)((_, _) => grey(Math.min(nits * picture.exposure, 65504 * 64.0)))
          device.queue.run("test/card") { list =>
            meter.measure(list, viewpoint, picture)
            tone.draw(list, picture, shown)
          }.await()
          picture.exposure = eye.follow(meter.poll(), seconds = 1)
        }
        val expected = ReferenceEyeTone.shown(grey(eye.toneOf(nits)), nitsOfWhite = nits / eye.toneOf(nits))
        val rgba = VulkanTestPixels.of(shown.whole).rgba(100, 100)
        assert(rgba.zip(expected).forall((seen, wanted) => Math.abs(seen - 255 * wanted) <= 1.2), s"$nits: $rgba, not ${expected.map(_ * 255)}")
      }
    }
  }

  deviceTest("the disc of the sun does not catch it, and what comes into view goes in without a step") {
    withScope { scope =>
      val measure = measuring(scope)
      val exposure = 0.18 / 4000
      def withDisc(radius: Double, nits: Double): Double =
        measure(exposure, (x, y) => grey(if (Math.hypot(x - 170.3, y - 90.6) < radius) nits else 4000 + 10 * y))

      val without = withDisc(radius = 0, nits = 0)
      val sun = withDisc(radius = 2, nits = 1.6e9)
      info(f"the sun ahead moves the reading by ${100 * (sun / without - 1)}%.2f %%")
      assert(Math.abs(sun / without - 1) < 0.01)

      val growing = (0 to 60).map(i => withDisc(radius = i * 0.5, nits = 1e6))
      val steepest = growing.zip(growing.drop(1)).map((before, after) => after / before - 1)
      info(f"a lamp that grows to 60 pixels: ${growing.last / without}%.3f in all, ${steepest.max}%.4f at most by a step of a pixel")
      assert(steepest.forall(step => step > -0.004 && step < 0.03))
    }
  }

  deviceTest("a lamp at night: with its glare the reading goes up to the veil, smoothly, and an eye used to it is not blind; without it is") {
    withScope { scope =>
      val glare = scope(new Glare(glsl))
      val tone = scope(new EyeTone(glsl, glare))
      val picture = scope(new HdrPicture("test", width, height, samples = 1))
      val shown = PaintedPictures.shownOf(scope, picture)
      val road = 0.01

      /** what an eye is used to in the end, and how a place 10 degrees off the lamp is shown to it */
      def seen(meter: Meter, lamp: Double, strength: Double = 1): (nits: Double, shown: Int) = {
        glare.strength = strength
        val eye = new EyeAdaptation
        for (_ <- 0 until 30) {
          paint(picture)((x, y) => grey(Math.min((if (Math.hypot(x - 100, y - 100) < 1.5) lamp else road) * picture.exposure, 65504 * 64.0)))
          device.queue.run("test/lamp") { list =>
            tone.prepare(list, viewpoint, picture)
            meter.measure(list, viewpoint, picture)
            tone.draw(list, picture, shown)
          }.await()
          picture.exposure = eye.follow(meter.poll(), seconds = 2)
        }
        (eye.nits, VulkanTestPixels.of(shown.whole).rgba(140, 100)(1))
      }

      val withGlare = scope(new Meter(glsl, glare, inFlight = 1))
      val ofLamps = (0 to 8).map(i => seen(withGlare, lamp = 100 * Math.pow(4, i)))
      val ofPicture = seen(scope(new Meter(glsl, inFlight = 1)), lamp = 6.6e6)
      info(s"lamps of 100 to 6.6e6 cd/m2: used to ${ofLamps.map(it => f"${it.nits}%.3g").mkString(", ")}, shown ${ofLamps.map(_.shown).mkString(", ")}; by the picture alone $ofPicture")
      assert(ofLamps.zip(ofLamps.drop(1)).forall((less, more) => more.nits > 0.99 * less.nits && more.nits < 5 * less.nits))
      assert(ofLamps.forall(_.shown < 235) && ofPicture.shown > 250)

      val strengths = ArraySeq(0.1, 0.3, 1.0, 3.0, 10.0, 30.0, 100.0)
      val ofStrengths = strengths.map(seen(withGlare, lamp = 6.6e6, _))
      info(s"strengths of ${strengths.mkString(", ")}: used to ${ofStrengths.map(it => f"${it.nits}%.3g").mkString(", ")}, shown ${ofStrengths.map(_.shown).mkString(", ")}")
      for (((weak, less), (strong, more)) <- strengths.zip(ofStrengths).zip(strengths.zip(ofStrengths).drop(1)))
        assert(more.nits > less.nits && more.nits < 1.01 * strong / weak * less.nits)
      assert(ofStrengths.forall(_.shown < 235))
    }
  }

  deviceTest("the strength of a glare changes between two frames: a reading changes by no more than it did; at 0 it is that of a meter without a glare") {
    withScope { scope =>
      val glare = scope(new Glare(glsl))
      val withGlare = scope(new Meter(glsl, glare, inFlight = 1))
      val picture = scope(new HdrPicture("test", width, height, samples = 1))
      picture.exposure = 1
      paint(picture)((x, y) => grey(if (Math.hypot(x - 100, y - 100) < 1.5) 1e6 else 0.01))

      def read(strength: Double, meter: Meter = withGlare): Double = {
        glare.strength = strength
        device.queue.run("test/strength") { list =>
          glare.draw(list, viewpoint, picture)
          meter.measure(list, viewpoint, picture)
        }.await()
        meter.poll()
      }

      val none = read(0)
      assert(read(1e-6) < 1.05 * none && read(1e-6) > none)
      val strengths = Iterator.iterate(0.01)(_ * 1.1).takeWhile(_ < 100).toSeq
      val readings = strengths.map(read(_))
      assert(readings.zip(readings.drop(1)).forall((before, after) => after > before && after < 1.11 * before))
      assert(readings.forall(_.isFinite) && read(0) == none && read(0, scope(new Meter(glsl, inFlight = 1))) == none)
    }
  }

  deviceTest("a lamp that its screen can show is read whole and has no halo") {
    withScope { scope =>
      val glare = scope(new Glare(glsl))
      val picture = scope(new HdrPicture("test", width, height, samples = 1))
      picture.exposure = 1 / 100.0
      paint(picture)((x, y) => grey(if (x / 60 % 2 == 0) 4 else 0.01))
      val meters = ArraySeq(scope(new Meter(glsl, glare, inFlight = 1)), scope(new Meter(glsl, inFlight = 1)))
      def nits(screen: Screen): ArraySeq[Double] = {
        device.queue.run("test/meter") { list =>
          glare.draw(list, viewpoint, picture, ArraySeq(screen))
          meters.foreach(_.measure(list, viewpoint, picture))
        }.await()
        meters.map(_.poll())
      }
      val Seq(withoutHalo, plain) = nits(Screen(VulkanSignal.Hdr10, peak = 1000)): @unchecked
      val Seq(withHalo, _) = nits(Screen.neutral): @unchecked
      assert(withoutHalo == plain && withHalo > 1.2 * plain)
    }
  }

  deviceTest("light ahead counts more than light aside") {
    withScope { scope =>
      val measure = measuring(scope)
      def patch(middleX: Int): Double = measure(0.001, (x, y) => grey(if (Math.abs(x - middleX) < 30 && Math.abs(y - 100) < 60) 1000 else 10))

      assert(patch(160) > 1.5 * patch(30))
    }
  }

  displaysTest("three displays are read as one view: each counts by the angles it is seen at") {
    withScope { scope =>
      val cockpit = TestCameras.cockpit(Pga3dMotor.id, 120, 80)
      val measure = measuring(scope, cockpit)
      def lit(display: Int): Double = measure(0.001, (x, _) => grey(if (x / 120 == display) 1000 else 10))

      assert(Math.abs(measure(0.001, (_, _) => grey(50)) / 50 - 1) < 0.003)
      assert(lit(1) > 1.5 * lit(0) && lit(1) > 1.5 * lit(2))
    }
  }

  deviceTest("NaN and infinity are passed over; a picture of nothing else leaves the reading, black is a very dark light") {
    withScope { scope =>
      val measure = measuring(scope)
      val read = measure(0.01, (x, y) => if (x % 40 == 5) grey(Double.NaN) else grey(20))
      assert(Math.abs(read / 20 - 1) < 0.003)
      assert(measure(0.01, (_, _) => grey(Double.NaN)) == read)
      val black = measure(0.01, (_, _) => grey(0))
      assert(black > 0 && black < 1e-5)
    }
  }

  deviceTest("a picture may be another one each frame, of any size and samples: the light an eye is used to does not jump, nor when the glare grows weaker and stronger") {
    withScope { scope =>
      val glare = scope(new Glare(glsl))
      val meter = scope(new Meter(glsl, glare))
      val tone = scope(new EyeTone(glsl, glare))
      val eye = new EyeAdaptation
      val sizes = ArraySeq((160, 100, 1), (320, 200, 4), (64, 40, 4), (320, 200, 1), (161, 97, 4))
      val used = (0 until 40).map { frame =>
        val (width, height, samples) = sizes(frame % sizes.length)
        val picture = new HdrPicture("test", width, height, samples = samples)
        val shown = PaintedPictures.shownOf(scope, picture)
        try {
          picture.exposure = eye.follow(meter.poll(), seconds = 1.0 / 60)
          glare.strength = Seq(1.0, 0.0, 30.0, 0.2)(frame % 4)
          val view = Viewpoint(camera, picture)
          device.uploads.writeImage(picture.resolved) { texels =>
            for (i <- 0L until width * height * 4L) {
              val stored = if (i % 4 == 3) Float.NaN else (400 * picture.scale).toFloat
              texels.setAtIndex(java.lang.foreign.ValueLayout.JAVA_SHORT, i, java.lang.Float.floatToFloat16(stored))
            }
          }
          device.queue.run("test/other") { list =>
            tone.prepare(list, view, picture)
            meter.measure(list, view, picture)
            tone.draw(list, picture, shown)
          }.await()
          val green = VulkanTestPixels.of(shown.whole).rgba(width / 2, height / 2)(1)
          assert(Math.abs(green - 255 * SrgbCurve.fromLinear(400 * picture.exposure)) <= 1, s"frame $frame")
        } finally picture.close()
        eye.nits
      }
      assert(used.dropWhile(_ == 0).forall(nits => Math.abs(nits / 400 - 1) < 0.005) && used.last > 0, used)
    }
  }

  deviceTest("a reading is of as many measures ago as frames are in flight, 0 before; nobody waits for it") {
    withScope { scope =>
      val meter = scope(new Meter(glsl, inFlight = 2))
      val picture = scope(new HdrPicture("test", 64, 40, samples = 1))
      val small = Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, 0, 0, 64, 40)))
      picture.exposure = 0.01
      val read = (1 to 5).map { i =>
        paint(picture)((_, _) => grey(10.0 * i * 0.01))
        device.queue.run("test/meter")(meter.measure(_, small, picture)).await()
        Math.round(meter.poll() / 10)
      }
      assert(read == Seq(0, 1, 2, 3, 4))
    }
  }
}
