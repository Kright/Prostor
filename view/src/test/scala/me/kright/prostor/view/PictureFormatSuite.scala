package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** pictures of each format and number of samples, and going from one to another */
class PictureFormatSuite extends GlslDeviceSuite {
  private val packed = VulkanFormat.B10G11R11Float
  private val card = 0.18 / Math.PI

  private def samplesOf(format: VulkanFormat)(using VulkanDevice): ArraySeq[Int] = HdrPicture.samplesOn(device.physical, format)

  /** @param mantissa bits of it that are stored */
  private def nearest(stored: Double, mantissa: Int): Double = {
    val step = Math.scalb(1.0, Math.max(Math.getExponent(stored), -14) - mantissa)
    Math.max(0.0, Math.floor(stored / step + 0.5) * step)
  }

  deviceTest("in B10G11R11F each channel is the nearest that it can be, from the least step to 32000; what is negative is 0, NaN stays to be seen") {
    val random = new Random(1)
    val lights = ArraySeq.fill(64 * 64 - 4) {
      def light: Float = (Math.pow(2, random.between(-22.0, 14.9)) * 64).toFloat
      Radiance(light, light, light)
    } ++ ArraySeq(Radiance(0, 0, 0), Radiance(-1, 64, -1e-6), Radiance(Double.NaN, 1, 1), Radiance(1, 1, Double.NaN))
    withScope { scope =>
      val drawer = scope(new TestLights(glsl))
      for (samples <- samplesOf(packed)) {
        val picture = scope(new HdrPicture("test", 64, 64, samples = samples, colorFormat = packed))
        picture.exposure = 1
        val seen = drawer.drawn(picture, lights(_))
        for ((x, y) <- seen.all) {
          val light = lights(y * 64 + x)
          for ((nits, channel) <- ArraySeq(light.r, light.g, light.b).zipWithIndex) {
            val found = seen.texel(x, y, channel)
            if (nits.isNaN) assert(found.isNaN, s"$found in the channel $channel, $samples samples; all: ${(0 until 3).map(seen.texel(x, y, _))}")
            else assert(found == nearest(nits / 64, if (channel == 2) 5 else 6), s"${nits / 64} in the channel $channel, $samples samples")
          }
        }
      }
    }
  }

  deviceTest("a grey card in B10G11R11F is as bright as in RGBA16F within 0.2 %, from noon to a night with stars, in the light of the middle and under it") {
    withScope { scope =>
      val drawer = scope(new TestLights(glsl))
      for (samples <- samplesOf(packed).filter(_ <= 4)) {
        val halves = scope(new HdrPicture("test", 128, 32, samples = samples))
        val small = scope(new HdrPicture("test", 128, 32, samples = samples, colorFormat = packed))
        var worst = 0.0
        for (stops <- 0 to 28; under <- ArraySeq(0, 4)) {
          val lux = 100_000 * Math.pow(2, -stops)
          for (picture <- ArraySeq(halves, small)) picture.exposure = 1 / (3 * lux * card)

          // the light falls to a half over the card
          def light(i: Int): Radiance = {
            val nits = lux * card * Math.pow(2, -under - i.toDouble / (128 * 32))
            Radiance(nits, nits, nits)
          }
          def mean(pixels: HdrTestPixels): Seq[Double] = for (channel <- 0 until 3) yield pixels.all.map((x, y) => pixels.texel(x, y, channel)).sum
          for ((small, exact) <- mean(drawer.drawn(small, light)).zip(mean(drawer.drawn(halves, light)))) {
            worst = Math.max(worst, Math.abs(small / exact - 1))
          }
        }
        info(f"$samples samples: off by ${worst * 100}%.3f %% at most")
        assert(worst < 0.002)
      }
    }
  }

  deviceTest("a card has the numbers of samples it tells, for pictures of both formats, and no other") {
    for (format <- HdrPicture.colorFormats; samples <- ArraySeq.tabulate(7)(1 << _)) withScope { scope =>
      val isMade = try {
        val picture = scope(new HdrPicture("test", 8, 8, samples = samples, colorFormat = format))
        device.queue.run("test/clear")(list => list.render(picture.cleared)(_ => ()))
        true
      } catch {
        case _: VulkanException => false
      }
      assert(samplesOf(format).contains(samples) == isMade, s"$samples samples of $format")
    }
    assert(samplesOf(VulkanFormat.Rgba16Float).contains(4) && samplesOf(packed).contains(1))
    val refused = intercept[IllegalArgumentException](new HdrPicture("test", 8, 8, colorFormat = VulkanFormat.Rgba8))
    assert(refused.getMessage == "test: a picture of Rgba8, and light is kept in Rgba16Float or B10G11R11Float")
  }

  deviceTest("a pixel of a packed picture tells its light and its place") {
    withScope { scope =>
      val dots = scope(new TestDots(glsl))
      val picture = scope(new HdrPicture("test", 32, 32, colorFormat = packed))
      picture.exposure = Exposure.ofEv100(9)
      val viewpoint = Viewpoint(Camera(Pga3dMotor.id, fovY = 1, aspect = 1), picture)
      val asked = new Array[HdrPixel](1)
      device.queue.run("test/pixel") { list =>
        val camera = viewpoint.groups(0).cameras(0)
        dots.draw(list, picture, picture.cleared, viewpoint, ArraySeq(Dot(camera.eye + camera.towards(0.5, 0.5) * 20, radius = 9, Radiance(1000, 200, 3000))))
        asked(0) = scope(picture.pixel(list, viewpoint, 16, 16))
      }
      val seen = asked(0).await()
      val light = seen.radiance
      assert(Math.abs(light.r / 1000 - 1) < 0.008 && Math.abs(light.g / 200 - 1) < 0.008 && Math.abs(light.b / 3000 - 1) < 0.016 && Math.abs(seen.distance - 20) < 0.01)
    }
  }

  deviceTest("a rectangle of a picture is in memory as half floats of its light, by the exposure it was drawn with, of each eye") {
    withScope { scope =>
      val dots = scope(new TestDots(glsl))
      val camera = Camera(Pga3dMotor.id, fovY = 1, aspect = 2)
      val lights = ArraySeq(Radiance(1000, 200, 3000), Radiance(20, 40_000, 90))
      for (format <- HdrPicture.colorFormats; samples <- ArraySeq(1, 4); layers <- 1 to 2) {
        val picture = scope(new HdrPicture("test", 64, 32, layers, samples, format))
        picture.exposure = Exposure.ofEv100(9)
        val viewpoint = Viewpoint(camera.eye, ArraySeq(ViewGroup(ArraySeq.fill(layers)(camera), 0, 0, 64, 32)))
        var asked = ArraySeq.empty[HdrPixels]
        device.queue.run("test/pixels") { list =>
          val placed = ArraySeq(10, 40).zip(lights).map((x, light) => Dot(camera.eye + camera.towards((x + 0.5) / 64, 8.5 / 32) * 20, radius = 5, light))
          dots.draw(list, picture, picture.cleared, viewpoint, placed)
          asked = ArraySeq.tabulate(layers)(layer => scope(picture.pixels(list, x = 8, y = 5, width = 40, height = 7, layer)))
        }
        picture.exposure = 1
        for (pixels <- asked) {
          assert(pixels.width == 40 && pixels.height == 7 && pixels.await().byteSize == 40 * 7 * 8)
          assert(pixels.exposure == Exposure.ofEv100(9) && pixels.nitsOfOne == 64 / Exposure.ofEv100(9))
          for ((x, light) <- ArraySeq(10, 40).zip(lights)) {
            val seen = pixels.radiance(x - 8, 3)
            for ((nits, expected) <- ArraySeq(seen.r -> light.r, seen.g -> light.g, seen.b -> light.b)) assert(Math.abs(nits / expected - 1) < 0.03, s"$format, $samples samples: $seen")
          }
          assert(pixels.radiance(20, 3) == Radiance(0, 0, 0))
        }
        val refused = intercept[IllegalArgumentException](device.queue.run("test/pixels")(picture.pixels(_, x = 30, y = 0, width = 40, height = 7)))
        assert(refused.getMessage.nn.contains("test of 64x32 is asked for 40x7 at 30, 0"))
      }
    }
  }

  deviceTest("pipelines made for another kind of picture are all that a program draws into it with, and the picture is that of a program that began with it") {
    withScope { scope =>
      val random = new Random(2)
      val kinds = for (format <- HdrPicture.colorFormats; samples <- samplesOf(format).filter(_ <= 8)) yield HdrPicture.formats(samples, colorFormat = format)
      val dots = scope(new TestDots(glsl))
      val equal = VulkanPipelineState(depthCompare = VulkanCompare.Equal, depthWrite = false)
      val camera = Camera(Pga3dMotor.id, fovY = 1, aspect = 1)
      val shown = ArraySeq.fill(20)(Dot(camera.eye + camera.towards(random.nextDouble(), random.nextDouble()) * random.between(1.0, 50.0), radius = 9, Dot.gray(random.between(10.0, 1e4))))

      def pictured(program: TestDots, formats: VulkanTargetFormats): Seq[Byte] = withScope { ofPicture =>
        val picture = ofPicture(new HdrPicture("test", 64, 64, samples = formats.samples, colorFormat = formats.colors(0)))
        assert(picture.formats == formats)
        device.queue.run("test/dots") { list =>
          val viewpoint = Viewpoint(camera, picture)
          program.draw(list, picture, picture.depthOnly, viewpoint, shown)
          program.draw(list, picture, picture.colorOverDepth, viewpoint, shown, equal)
          picture.resolve(list)
        }
        HdrTestPixels.of(picture).stored.toSeq
      }

      pictured(dots, kinds(0))
      for (formats <- random.shuffle(kinds) ++ kinds) {
        HdrPicture.prepare(formats, like = kinds(0))
        val before = (dots.colored.pipelines.size, dots.depthOnly.pipelines.size)
        val seen = pictured(dots, formats)
        assert((dots.colored.pipelines.size, dots.depthOnly.pipelines.size) == before, s"for $formats a pipeline was made in the frame")
        assert(seen == withScope(ofFresh => pictured(ofFresh(new TestDots(glsl)), formats)), s"$formats")
      }
      assert(dots.colored.pipelines.size == kinds.size && dots.depthOnly.pipelines.size == kinds.map(_.samples).distinct.size)
    }
  }
}
