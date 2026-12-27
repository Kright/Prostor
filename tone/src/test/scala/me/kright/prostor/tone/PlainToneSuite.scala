package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.tone.PaintedPictures.{grey, pictureOf, shownOf, stored}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.Pad

import scala.collection.immutable.ArraySeq
import scala.util.Random

class PlainToneSuite extends VulkanGlslSuite {
  private def drawn(picture: HdrPicture, shown: VulkanImage)(using VulkanDevice): Unit = withScope { scope =>
    val tone = scope(new PlainTone(glsl))
    device.queue.run("test/tone") { list =>
      picture.resolve(list)
      tone.draw(list, picture, shown)
    }
  }

  private def lights(seen: HdrTestPixels, x: Int, y: Int): Seq[Double] = Seq.tabulate(3)(channel => seen.texel(x, y, channel) / HdrPicture.white)

  deviceTest("greys of 0.18, 0.5 and 0.8 of white come out as sRGB says, a brighter one bent, at three exposures") {
    withScope { scope =>
      val dots = scope(new TestDots(glsl))
      val camera = Camera(Pga3dMotor.id, fovY = 1.0, aspect = 2.0)
      val expected = Seq(0.18 -> 118, 0.5 -> 188, 0.8 -> 231, 1.0 -> 247)
      for (ev <- ArraySeq(-3, 9, 15)) {
        val picture = scope(new HdrPicture("test", width = 64, height = 32))
        picture.exposure = Exposure.ofEv100(ev)
        val shown = shownOf(scope, picture)
        val placed = for (((light, _), i) <- expected.zipWithIndex)
          yield Dot(camera.eye + camera.towards((i + 0.5) / 4, 0.5) * 5, radius = 7, Dot.gray(light / picture.exposure))
        device.queue.run("test/dots")(dots.draw(_, picture, picture.cleared, Viewpoint(camera, picture), placed.to(ArraySeq)))
        drawn(picture, shown)
        val seen = VulkanTestPixels.of(shown.whole)
        for (((light, byte), i) <- expected.zipWithIndex) {
          val rgba = seen.rgba(16 * i + 8, 16)
          assert(rgba.take(3).forall(channel => Math.abs(channel - byte) <= 1) && rgba(3) == 255, s"$light of white at EV $ev: $rgba")
        }
        assert(seen.rgba(0, 0) == Seq(0, 0, 0, 255))
      }
    }
  }

  deviceTest("the curve rises everywhere, is a straight line up to 0.8, goes on from there without a step and stays within white") {
    val even = ArraySeq.tabulate(2048)(i => stored(i / 1024.0))
    val brighter = ArraySeq.tabulate(2048)(i => stored(2 * Math.pow(65504 * 64 / 2.0, i / 2047.0)))
    withScope { scope =>
      val picture = pictureOf(scope, width = 256, (even ++ brighter).map(grey))
      val shown = shownOf(scope, picture)
      val fine = shownOf(scope, picture, VulkanFormat.Rgba32Float)
      drawn(picture, shown)
      drawn(picture, fine)
      val bytes = VulkanTestPixels.of(shown.whole)
      val texels = PaintedPictures.floatsOf(fine.whole)
      val noiseOfFloat = 1e-6
      val seen = (even ++ brighter).indices.map(i => SrgbCurve.toLinear(texels(i * 4)))
      for ((light, i) <- (even ++ brighter).zipWithIndex) {
        assert(ReferenceTone.isNear(bytes.rgba(i % 256, i / 256), grey(light)), s"$light of white")
        assert(Math.abs(seen(i) - ReferenceTone.curve(light)) < 1e-4, s"$light of white")
        if (light <= 0.8) assert(Math.abs(seen(i) - light) < 1e-4)
        if (i > 0) assert(seen(i) > seen(i - 1) - noiseOfFloat, s"$light of white")
        if (i > 0 && i < even.size) assert(seen(i) > seen(i - 1), s"$light of white")
      }
      assert(seen.last <= 1 + noiseOfFloat)
    }
  }

  deviceTest("displays side by side in one picture are shown each in an image of its own size; a part that is not inside is refused by name") {
    withScope { scope =>
      val colors = ArraySeq.tabulate(12 * 4)(i => grey((i + 1) / 64.0))
      val picture = pictureOf(scope, width = 12, colors)
      def shownOf(width: Int, height: Int): VulkanImage =
        scope(new VulkanImage(VulkanImageInfo(s"shown/$width", VulkanFormat.Rgba8, width, height, target = true)))
      val left = shownOf(5, 4)
      val right = shownOf(7, 3)
      val tone = scope(new PlainTone(glsl))
      device.queue.run("test/parts") { list =>
        tone.drawPart(list, picture, left, x = 0, y = 0)
        tone.drawPart(list, picture, right, x = 5, y = 1)
      }
      for ((shown, atX, atY) <- Seq((left, 0, 0), (right, 5, 1))) {
        val seen = VulkanTestPixels.of(shown.whole)
        for ((x, y) <- seen.all) assert(ReferenceTone.isNear(seen.rgba(x, y), colors((y + atY) * 12 + x + atX)), s"${shown.label}: $x, $y")
      }
      for ((x, y) <- Seq((6, 0), (5, 2), (-1, 0), (0, -1))) {
        val message = intercept[IllegalArgumentException](device.queue.run("test/outside")(tone.drawPart(_, picture, right, x, y))).getMessage.nn
        assert(message.contains(s"shown/7 of 7x3, layers: 1, shows what is at $x, $y of test of 12x4") && message.contains("not inside"), message)
      }
    }
  }

  deviceTest("a bright colour keeps its hue; a channel below zero is black") {
    val ofLamp = Seq(1.0, 0.25, 0.0625)
    val random = new Random(31)
    val lamps = ArraySeq.tabulate(64)(i => ofLamp.map(_ * Math.pow(2, i / 4.0 - 4)))
    val others = ArraySeq.fill(192)(Seq.fill(3)(stored(Math.pow(2, random.between(-8.0, 12.0)))))
    val outside = ArraySeq(Seq(-0.5, 0.5, 2.0), Seq(-1.0, -2.0, -3.0), Seq(0.0, 0.0, 0.0), Seq(0.25, -8.0, 0.0)) ++ ArraySeq.fill(60)(grey(0))
    val colors = lamps ++ others ++ outside
    withScope { scope =>
      val picture = pictureOf(scope, width = 64, colors)
      val shown = shownOf(scope, picture)
      drawn(picture, shown)
      val seen = VulkanTestPixels.of(shown.whole)
      for ((color, i) <- colors.zipWithIndex) assert(ReferenceTone.isNear(seen.rgba(i % 64, i / 64), color), s"$color")
      for (i <- lamps.indices.drop(24)) {
        val Seq(red, green, blue) = seen.rgba(i, 0).take(3).map(byte => SrgbCurve.toLinear(byte / 255.0)): @unchecked
        assert(Math.abs(green / red - 0.25) < 0.005 && Math.abs(blue / red - 0.0625) < 0.0025, s"${lamps(i)}: $red, $green, $blue")
      }
    }
  }

  deviceTest("NaN and infinity in any channel are magenta, their neighbours stay") {
    val broken = for (value <- ArraySeq(Double.NaN, Double.PositiveInfinity, Double.NegativeInfinity); channel <- 0 until 3)
      yield Seq(0.5, 0.25, 0.75).updated(channel, value)
    val colors = broken.flatMap(color => ArraySeq(color, grey(0.5)))
    withScope { scope =>
      val picture = pictureOf(scope, width = colors.size, colors)
      val shown = shownOf(scope, picture)
      drawn(picture, shown)
      val seen = VulkanTestPixels.of(shown.whole)
      for ((color, i) <- colors.zipWithIndex) {
        if (i % 2 == 0) assert(seen.rgba(i, 0) == Seq(255, 0, 255, 255), s"$color") else assert(ReferenceTone.isNear(seen.rgba(i, 0), color))
      }
    }
  }

  deviceTest("layer by layer: the picture of each eye goes into its own layer") {
    val random = new Random(32)
    val eyes = Seq.fill(2)(ArraySeq.fill(16 * 9)(Seq.fill(3)(stored(random.between(0.0, 3.0)))))
    withScope { scope =>
      val picture = pictureOf(scope, width = 16, eyes*)
      val shown = shownOf(scope, picture)
      drawn(picture, shown)
      for ((colors, layer) <- eyes.zipWithIndex) {
        val seen = VulkanTestPixels.of(shown.view(layers = layer to layer))
        for ((x, y) <- seen.all) assert(ReferenceTone.isNear(seen.rgba(x, y), colors(y * 16 + x)), s"at $x, $y of the layer $layer")
      }
    }
  }

  private val sun = DirectionalLight(Pga3dVector(-0.5, 0.7, -0.6).normalizedByNorm, Illuminance(100_000, 95_000, 88_000))
  private val environment = new PlainEnvironment(sky = Radiance(3000, 5000, 9000), ground = Radiance(2500, 2100, 1500), sun)

  /** gold, red, white; from the left rough 0 to 1
   *
   * @param center of all of them */
  private def spheres(center: Pga3dVector): ArraySeq[TestSphere] = {
    val materials = ArraySeq((color = Radiance(1.0, 0.71, 0.29), metallic = 1f), (color = Radiance(0.6, 0.03, 0.03), metallic = 0f),
      (color = Radiance(0.8, 0.8, 0.8), metallic = 0f))
    for ((material, row) <- materials.zipWithIndex; column <- ArraySeq.range(0, 6)) yield {
      TestSphere(center + Pga3dVector((2.5 - column) * 1.1, (1 - row) * 1.1, 0), radius = 0.5f, material.color, material.metallic,
        roughness = column / 5f, Pad())
    }
  }

  private def spheresTest(where: String, file: String, viewpoint: Viewpoint, spheres: ArraySeq[TestSphere]): Unit = {
    deviceTest(s"spheres under the plain environment, to look at, $where: every pixel is what doubles make of the resolved picture") {
      withScope { scope =>
        val program = scope(new TestSpheres(glsl, environment))
        val last = viewpoint.groups.last
        val picture = scope(new HdrPicture("test", last.x + last.width, last.height, layers = last.cameras.size))
        picture.exposure = Exposure.ofEv100(14.5)
        val shown = shownOf(scope, picture)
        device.queue.run("test/spheres")(program.draw(_, viewpoint, picture, spheres))
        drawn(picture, shown)
        for (layer <- 0 until picture.layers) {
          val seen = VulkanTestPixels.of(shown.view(layers = layer to layer)).save(if (picture.layers == 1) file else s"$file-$layer")
          val hdr = HdrTestPixels.of(picture, layer)
          for ((x, y) <- seen.all) assert(ReferenceTone.isNear(seen.rgba(x, y), lights(hdr, x, y)), s"at $x, $y of the layer $layer")
          assert(seen.all.count((x, y) => lights(hdr, x, y).max > 1) > 100)
        }
      }
    }
  }

  private val ahead = Camera(Pga3dMotor.id, fovY = 0.4, aspect = 1.6)
  spheresTest("on one display", "spheres", Viewpoint(ahead.eye, ArraySeq(ViewGroup(ahead, x = 0, y = 0, width = 1280, height = 800))),
    spheres(center = Pga3dVector(0, 0, 12)))
  spheresTest("on three displays side by side", "spheres-displays", TestCameras.cockpit(Pga3dMotor.id, width = 512, height = 288),
    spheres(center = Pga3dVector(0, 0, 4)))
  spheresTest("for two eyes", "spheres-eye", TestCameras.headset(width = 512, height = 512), spheres(center = Pga3dVector(0, 1.7, -4)))

  deviceTest("images of other sizes and formats are drawn into in turn; those that are closed are forgotten") {
    withScope { scope =>
      val tone = scope(new PlainTone(glsl))
      for (width <- ArraySeq(8, 16, 24)) withScope { ofSize =>
        val picture = pictureOf(ofSize, width, ArraySeq.fill(width)(grey(0.5)))
        val both = ArraySeq(VulkanFormat.Rgba8, VulkanFormat.Bgra8).map(shownOf(ofSize, picture, _))
        for (_ <- 0 until 2; shown <- both) {
          device.queue.run("test/tone")(tone.draw(_, picture, shown))
          assert(VulkanTestPixels.of(shown.whole).rgba(width - 1, 0) == Seq(188, 188, 188, 255))
        }
        assert(tone.passes.images.forall(both.contains) && tone.passes.images.size == 2)
      }
    }
  }

  deviceTest("refused by name: an image of another size, of other layers, one that encodes by itself") {
    withScope { scope =>
      val tone = scope(new PlainTone(glsl))
      val picture = scope(new HdrPicture("main", width = 16, height = 8, samples = 1))
      def refusal(width: Int, height: Int, layers: Int = 0, format: VulkanFormat = VulkanFormat.Rgba8): String = {
        val shown = scope(new VulkanImage(VulkanImageInfo("screen", format, width, height, layers = layers, target = true)))
        intercept[IllegalArgumentException](device.queue.run("test/refused")(tone.draw(_, picture, shown))).getMessage.nn
      }

      assert(refusal(16, 9).contains("main of 16x8, layers: 1, is shown in screen of 16x9, layers: 1: they must be equal"))
      assert(refusal(15, 8).contains("screen of 15x8, layers: 1"))
      assert(refusal(16, 8, layers = 2).contains("screen of 16x8, layers: 2"))
      assert(refusal(16, 8, format = VulkanFormat.Rgba8Srgb).contains("screen is Rgba8Srgb"))
    }
  }
}
