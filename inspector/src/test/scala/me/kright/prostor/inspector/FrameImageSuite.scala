package me.kright.prostor.inspector

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.imgui.ImGuiTestPicture
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import org.scalatest.Assertion

import java.lang.foreign.{MemorySegment, ValueLayout}
import java.util.concurrent.atomic.AtomicBoolean
import scala.collection.immutable.ArraySeq
import scala.util.Random

class FrameImageSuite extends VulkanDeviceSuite {
  private def isNear(shown: Seq[Int], expected: Seq[Int], error: Int = 2): Assertion =
    assert(shown.zip(expected).forall((a, b) => Math.abs(a - b) <= error), s"$shown is not $expected")

  private def srgb(light: Double): Int =
    Math.round(255 * SrgbCurve.fromLinear(light)).toInt

  private def target(label: String, format: VulkanFormat = VulkanFormat.Rgba8, samples: Int = 1, size: Int = 64)(using VulkanDevice): VulkanImage =
    new VulkanImage(VulkanImageInfo(label, format, size, size, samples = samples, target = true))

  private def cleared(image: VulkanImage, red: Float, green: Float, blue: Float, store: Boolean = true): VulkanRenderPass =
    new VulkanRenderPass("test/cleared", ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(red, green, blue, 1f), store)))

  /** a row of texels of floats */
  private def row(scope: CloseableScope, label: String, format: VulkanFormat, texels: Float*)(using VulkanDevice): VulkanImage = {
    val floats = format.blockBytes / 4
    val image = scope(new VulkanImage(VulkanImageInfo(label, format, texels.length, 1)))
    val bytes = new Array[Byte](texels.length * format.blockBytes)
    for (x <- texels.indices; channel <- 0 until floats) {
      MemorySegment.ofArray(bytes).set(ValueLayout.JAVA_FLOAT_UNALIGNED, (x * floats + channel) * 4L, if (channel == 3) 1f else texels(x))
    }
    VulkanTestPictures.upload(image.whole, bytes)
    image
  }

  for (format <- Seq(VulkanFormat.Rgba8, VulkanFormat.Rgba8Srgb)) deviceTest(s"a picture of $format is shown as a display would show it") {
    withScope { scope =>
      scope(ImGuiTestPicture.gradient(format))
      val panel = scope(new FrameImageTestPanel)
      val look = panel.look("test/gradient")
      assert(look.width == 2 * look.height)
      for (x <- Seq(0.02, 0.3, 0.77, 0.98); y <- Seq(0.03, 0.4, 0.95)) {
        val (left, top) = ((x * look.width).toInt, (y * look.height).toInt)
        val texel = ImGuiTestPicture.texel(((left + 0.5) * 256 / look.width).toInt, ((top + 0.5) * 128 / look.height).toInt)
        isNear(look.at(x, y), texel.take(3), error = 1)
      }
      assert(panel.text.contains(s"256x128 $format"))
    }
  }

  for (format <- Seq(VulkanFormat.Bc2, VulkanFormat.Bc2Srgb)) deviceTest(s"a picture of $format is too") {
    withScope { scope =>
      scope(ImGuiTestPicture.packed(format))
      val panel = scope(new FrameImageTestPanel)
      isNear(panel.look("test/packed").center, Seq.fill(3)(ImGuiTestPicture.grey))
    }
  }

  deviceTest("each mip and each layer is shown by its number") {
    withScope { scope =>
      val image = scope(new VulkanImage(VulkanImageInfo("test/parts", VulkanFormat.Rgba8, 16, 16, mipLevels = 3, layers = 2)))
      for (mip <- 0 until 3; layer <- 0 until 2) {
        device.uploads.writeImage(image, mip, layer)(_.fill((40 * mip + 20 * layer + 10).toByte))
      }
      val panel = scope(new FrameImageTestPanel)
      for (mip <- 0 until 3; layer <- 0 until 2) assert(panel.look("test/parts", mip, layer).center == Seq.fill(3)(40 * mip + 20 * layer + 10))
      assert(panel.look("test/parts", mip = 7, layer = 9).center == Seq.fill(3)(110))
      assert(panel.text.contains("mip") && panel.text.contains("layer"))
    }
  }

  deviceTest("a picture of light is shown by a range of cd/m2, or of the numbers it holds, and what is no number is magenta") {
    withScope { scope =>
      val scale = 1.0 / 4096
      val nits = Seq(0.0, 500.0, 5000.0, 40000.0)
      row(scope, "test/light", VulkanFormat.Rgba32Float, nits.map(value => (value * scale).toFloat) :+ Float.NaN :+ Float.PositiveInfinity *)
      val panel = scope(new FrameImageTestPanel(scale))
      def shown(look: FrameImageTestLook): Seq[Seq[Int]] = Seq.tabulate(6)(i => look.at((i + 0.5) / 6, 0.5))

      for ((from, to) <- Seq((0.0, 10000.0), (400.0, 5000.0))) {
        panel.image.luminanceRange.set(from, to)
        val look = shown(panel.look("test/light"))
        for ((value, i) <- nits.zipWithIndex) isNear(look(i), Seq.fill(3)(srgb(Math.clamp((value - from) / (to - from), 0.0, 1.0))))
        assert(look.drop(4) == Seq.fill(2)(Seq(255, 0, 255)))
      }
      assert(panel.text.contains("cd/m²"))

      panel.image.numberRange.set(0.0, 2.0)
      val look = shown(panel.look("test/light", isRaw = true))
      for ((value, i) <- nits.zipWithIndex) isNear(look(i), Seq.fill(3)(srgb(Math.min(value * scale / 2, 1.0))))
      assert(!panel.text.contains("cd/m²") && panel.text.contains("number"))
    }
  }

  deviceTest("a range nobody has set is found in the image: the same light a thousand times as strong is the same picture, one sun in it does not blacken the rest, a depth goes from its nearest to its farthest") {
    withScope { scope =>
      val panel = scope(new FrameImageTestPanel)
      val light = Seq.fill(5)(1f) ++ Seq.fill(5)(2f) ++ Seq(1000f) ++ Seq.fill(5)(0f)
      def shown(label: String, texels: Seq[Float], format: VulkanFormat = VulkanFormat.Rgba32Float): Seq[Int] = {
        row(scope, label, format, texels*)
        val look = panel.look(label)
        texels.indices.map(i => look.at((i + 0.5) / texels.length, 0.5).head)
      }

      val faint = shown("test/faint", light)
      assert(shown("test/strong", light.map(_ * 1000)) == faint && faint(10) == 255 && faint(15) == 0 && faint(5) > faint(0))
      assert(shown("test/even", Seq.fill(5)(1f) ++ Seq.fill(5)(2f)).slice(4, 6) == Seq(srgb(0.5), 255))
      isNear(shown("test/deep", Seq(0.9f, 0.6f, 0.5f), VulkanFormat.D32Float), Seq(247, 82, 8), error = 3)
    }
  }

  deviceTest("a depth is shown by the distance: the near is bright, each tenfold is as much darker, the infinite is blue") {
    withScope { scope =>
      val (near, distances) = (0.1f, Seq(0.1f, 1f, 10f, 100f, 1000f, 5000f))
      row(scope, "test/depth", VulkanFormat.D32Float, distances.map(near / _) :+ 0f *)
      val panel = scope(new FrameImageTestPanel)
      panel.image.distanceRange.set(0.1, 1000.0)
      val look = panel.look("test/depth")
      val shown = Seq.tabulate(7)(i => look.at((i + 0.5) / 7, 0.5))
      for ((share, i) <- Seq(1.0, 0.75, 0.5, 0.25, 0.0, 0.0).zipWithIndex) isNear(shown(i), Seq.fill(3)((share * 255).toInt))
      isNear(shown(6), Seq(0, 26, 77))
      assert(panel.text.contains("near plane, m"))

      panel.image.distanceRange.set(1.0, 100.0)
      isNear(panel.look("test/depth").at(2.5 / 7, 0.5), Seq.fill(3)(128))
      isNear(panel.look("test/depth", isRaw = true).at(1.5 / 7, 0.5), Seq.fill(3)(26))
    }
  }

  deviceTest("one channel is grey, two are red and green") {
    withScope { scope =>
      val panel = scope(new FrameImageTestPanel)
      for ((format, shown) <- Seq(VulkanFormat.R8 -> Seq(100, 100, 100), VulkanFormat.Rg8 -> Seq(100, 100, 0))) {
        val image = scope(new VulkanImage(VulkanImageInfo(s"test/$format", format, 4, 4)))
        device.uploads.writeImage(image)(_.fill(100))
        assert(panel.look(s"test/$format").center == shown)
      }
    }
  }

  deviceTest("an image of several samples is resolved first and stays as it was, and the panel says so") {
    withScope { scope =>
      val color = scope(target("test/color", VulkanFormat.Rgba16Float, samples = 4))
      val depth = scope(target("test/depth", VulkanFormat.D32Float, samples = 4))
      val both = new VulkanRenderPass("test/both", ArraySeq(VulkanAttachment(color.whole, VulkanLoad.Clear(0.5f, 0.1f, 0f, 1f))),
        VulkanAttachment(depth.whole, VulkanLoad.ClearDepth(0.01f)))
      device.queue.run("test/both")(_.render(both)(_ => ()))
      val panel = scope(new FrameImageTestPanel)
      panel.image.numberRange.set(0.0, 1.0)
      panel.image.distanceRange.set(0.1, 1000.0)
      for (_ <- 0 until 2) isNear(panel.look("test/color").center, Seq(srgb(0.5), srgb(0.1), 0))
      assert(panel.text.contains("the mean of its samples") && panel.text.contains("4 samples"))
      isNear(panel.look("test/depth").center, Seq.fill(3)(128))
      assert(panel.text.contains(if (device.has(VulkanFeature.DepthResolveMinMax)) "the farthest of its samples" else "the first of its samples"))
    }
  }

  deviceTest("the layers of an image of several samples are resolved together, when each of them is written") {
    withScope { scope =>
      val eyes = scope(new VulkanImage(VulkanImageInfo("test/eyes", VulkanFormat.Rgba8, 16, 16, layers = 2, samples = 4, target = true)))
      def fill(layers: Range, red: Float): Unit = {
        val view = eyes.view(layers = layers)
        device.queue.run("test/fill")(_.render(new VulkanRenderPass("test/fill", ArraySeq(VulkanAttachment(view, VulkanLoad.Clear(red, 0f, 0f, 1f)))))(_ => ()))
      }
      val panel = scope(new FrameImageTestPanel)
      fill(0 to 0, 1f)
      assert(panel.look("test/eyes").center == Seq(0, 0, 0) && panel.text.contains("nothing is there"))
      fill(1 to 1, 0.4f)
      assert(panel.look("test/eyes").center == Seq(255, 0, 0) && panel.look("test/eyes", layer = 1).center == Seq(102, 0, 0))
    }
  }

  deviceTest("the mouse over the picture tells the numbers of the texel under it, and what they are in the unit of the range") {
    withScope { scope =>
      val scale = 1.0 / 4096
      row(scope, "test/light", VulkanFormat.Rgba32Float, 0.25f, 0.5f)
      row(scope, "test/depth", VulkanFormat.D32Float, 0.01f, 0f)
      row(scope, "test/broken", VulkanFormat.R32Float, Float.NaN, Float.PositiveInfinity)
      val panel = scope(new FrameImageTestPanel(scale))
      def seen(label: String, x: Float): String = {
        panel.panel.screen.panels.io.addMousePosEvent(x, 200)
        panel.look(label)
        for (_ <- 0 until 4) {
          device.queue.flush().await()
          panel.frame()
        }
        panel.text
      }
      assert(seen("test/light", x = 100).contains("0, 0: 0.25  0.25  0.25  1  = 1024  1024  1024 cd/m²"))
      assert(seen("test/light", x = 300).contains("1, 0: 0.5  0.5  0.5  1  = 2048  2048  2048 cd/m²"))
      assert(seen("test/depth", x = 100).contains("0, 0: 0.01  = 10 m"))
      assert(seen("test/depth", x = 300).contains("1, 0: 0  = nothing there"))
      assert(seen("test/broken", x = 100).contains("0, 0: NaN") && seen("test/broken", x = 300).contains("1, 0: Infinity"))
    }
  }

  deviceTest("the image is seen as the first `record` of a frame finds it, between two passes") {
    withScope { scope =>
      val image = scope(target("test/image"))
      val panel = scope(new FrameImageTestPanel)
      panel.image.choose("test/image")
      val look = panel.frame { list =>
        list.render(cleared(image, 1f, 0f, 0f))(_ => ())
        panel.image.record(list)
        list.render(cleared(image, 0f, 1f, 0f))(_ => ())
        panel.image.record(list)
      }
      assert(look.center == Seq(255, 0, 0) && panel.frame().center == Seq(0, 255, 0))
    }
  }

  deviceTest("what cannot be shown is black and the panel says why") {
    withScope { scope =>
      val panel = scope(new FrameImageTestPanel)
      def refused(label: String, why: String): Unit = {
        assert(panel.look(label).center == Seq(0, 0, 0))
        assert(panel.text.contains(why))
      }
      scope(target("test/new"))
      val dropped = scope(target("test/dropped"))
      device.queue.run("test/drops")(_.render(cleared(dropped, 1f, 1f, 1f, store = false))(_ => ()))

      refused("test/new", "nothing is there")
      refused("test/dropped", "nothing is there")
      refused("test/nobody", "there is no image of this label")
      refused(FrameImage.label, "it is the picture below")
      val written = scope(target("test/new"))
      device.queue.run("test/writes")(_.render(cleared(written, 1f, 1f, 1f))(_ => ()))
      assert(panel.look("test/new").center == Seq(255, 255, 255) && !panel.text.contains("nothing is there"))
    }
  }

  deviceTest("an image closed while it is looked at gives its place to the next of its label") {
    withScope { scope =>
      val panel = scope(new FrameImageTestPanel)
      for (samples <- Seq(1, 4)) {
        val first = scope(target("test/image", samples = samples))
        device.queue.run("test/red")(_.render(cleared(first, 1f, 0f, 0f))(_ => ()))
        assert(panel.look("test/image").center == Seq(255, 0, 0))

        val gone = panel.frame { list =>
          first.close()
          panel.image.record(list)
        }
        assert(gone.center == Seq(0, 0, 0) && panel.text.contains("there is no image of this label"))

        val next = scope(target("test/image", samples = samples, size = 100))
        device.queue.run("test/green")(_.render(cleared(next, 0f, 1f, 0f))(_ => ()))
        assert(panel.frame().center == Seq(0, 255, 0) && panel.text.contains("100x100"))
        next.close()
      }
    }
  }

  deviceTest("an image that another thread closes and makes anew all the time is looked at without a crash") {
    withScope { scope =>
      val panel = scope(new FrameImageTestPanel(width = 200, height = 200))
      panel.image.choose("test/image")
      val isOver = new AtomicBoolean
      val random = new Random(1)
      val maker = new Thread(() => while (!isOver.get) {
        val image = new VulkanImage(VulkanImageInfo("test/image", VulkanFormat.Rgba8, 16, 16))
        device.uploads.writeImage(image)(_.fill(200.toByte))
        Thread.sleep(random.nextInt(4), random.nextInt(1_000_000))
        image.close()
      })
      maker.start()
      var (seen, unseen) = (0, 0)
      try for (_ <- 0 until 400) {
        panel.frame().center match {
          case Seq(0, 0, 0) => unseen += 1
          case Seq(200, 200, 200) => seen += 1
          case other => fail(s"$other")
        }
      } finally {
        isOver.set(true)
        maker.join()
      }
      info(s"seen $seen times, $unseen times it was not there")
      assert(seen > 0)
    }
  }

  deviceTest("a panel that is not drawn records nothing, and gives its images back a second after the last look") {
    withScope { scope =>
      def ours: Seq[String] = device.lifetimes.live.collect { case image: VulkanImage => image.label }.filter(_.startsWith("inspector/"))
      val image = scope(target("test/image", samples = 4))
      device.queue.run("test/red")(_.render(cleared(image, 1f, 0f, 0f))(_ => ()))
      val panel = scope(new FrameImageTestPanel)
      panel.image.choose("test/image")
      def rowsOfRecord(): Int = {
        var rows = 0
        device.queue.run("test/closed") { list =>
          panel.image.record(list)
          rows = list.record.rowCount
        }
        rows
      }

      assert(rowsOfRecord() == 0 && ours.isEmpty)
      panel.frame()
      assert(ours.toSet == Set("inspector/image", "inspector/resolved"))
      assert(rowsOfRecord() == 0 && ours.size > 1)
      Thread.sleep(1010)
      assert(rowsOfRecord() == 0 && ours.isEmpty)
      assert(panel.frame().center == Seq(255, 0, 0))
    }
  }

  deviceTest("a frame that stands for more than a second between two calls of `record` shows the image all the same") {
    withScope { scope =>
      val image = scope(target("test/image"))
      device.queue.run("test/red")(_.render(cleared(image, 1f, 0f, 0f))(_ => ()))
      val panel = scope(new FrameImageTestPanel)
      panel.image.choose("test/image")
      val look = panel.frame { list =>
        panel.image.record(list)
        Thread.sleep(1010)
        panel.image.record(list)
      }
      assert(look.center == Seq(255, 0, 0))
    }
  }

  deviceTest("an image is chosen with the mouse, among those with the part of a label that is typed") {
    withScope { scope =>
      for (i <- 0 until 30) device.uploads.writeImage(scope(new VulkanImage(VulkanImageInfo(s"test/a$i", VulkanFormat.Rgba8, 8, 8))))(_.fill(50))
      device.uploads.writeImage(scope(new VulkanImage(VulkanImageInfo("test/wanted", VulkanFormat.Rgba8, 8, 8))))(_.fill(100))
      val panel = scope(new FrameImageTestPanel)
      val io = panel.panel.screen.panels.io
      def frames(): Unit = for (_ <- 0 until 3) panel.panel.frame(isLogged = false)
      def click(x: Float, y: Float): Unit = {
        io.addMousePosEvent(x, y)
        frames()
        for (isDown <- Seq(true, false)) {
          io.addMouseButtonEvent(0, isDown)
          frames()
        }
      }

      assert(panel.text.contains("choose an image"))
      click(100, 40)
      panel.panel.draw().save("chooser")
      io.addInputCharacter('w')
      frames()
      click(60, 85)
      assert(panel.frame().center == Seq(100, 100, 100))
      assert(panel.text.contains("8x8 Rgba8") && !panel.text.contains("choose an image"))
    }
  }
}
