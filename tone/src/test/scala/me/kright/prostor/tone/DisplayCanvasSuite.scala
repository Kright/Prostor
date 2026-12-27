package me.kright.prostor.tone

import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{DisplayArea, Displays, Dot, Exposure, GlslDeviceSuite, HdrPicture, HdrTestPixels, TestDots}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** a canvas in a loop written by hand, which goes from one kind of picture to another */
class DisplayCanvasSuite extends GlslDeviceSuite {
  private val windows = DisplayArea.row(ArraySeq((64, 48), (40, 30)))
  private val packed = VulkanFormat.B10G11R11Float

  private def dots(scale: Double): ArraySeq[Dot] = {
    val random = new Random(1)
    ArraySeq.fill(12)(Dot(Pga3dPoint(random.between(-9.0, 9.0), random.between(-4.0, 4.0), random.between(5.0, 20.0)), radius = 12 * scale, Dot.gray(random.between(10.0, 1e4))))
  }

  /** the light of the picture and what each window shows */
  private def drawn(canvas: DisplayCanvas, pass: TestDots, withBorder: Boolean = true)(using VulkanDevice): ArraySeq[Seq[Byte]] = {
    val ofWindows = Displays.fan(ArraySeq(-0.6, 0.0, 0.6), fovY = 0.6).viewpoint(Pga3dMotor.id, canvas.areas)
    val viewpoint = if (withBorder) canvas.withBorder(ofWindows) else ofWindows
    canvas.exposure = Exposure.ofEv100(9)
    device.queue.run("canvas") { list =>
      canvas.begin(list)
      pass.draw(list, canvas.picture, canvas.picture.kept, viewpoint, dots(canvas.images.scale))
      canvas.finish(list, viewpoint)
    }
    HdrTestPixels.of(canvas.picture).stored.toSeq +: canvas.shown.map(image => VulkanTestPixels.of(image.whole).bytes.toSeq)
  }

  deviceTest("a canvas goes to other samples, formats and scales and back, and each time shows what one that began with them shows, without a new pipeline") {
    withScope { scope =>
      val tone = scope(new PlainTone(glsl))
      val pass = scope(new TestDots(glsl))
      val canvas = scope(new DisplayCanvas("test", tone, windows))
      val first = drawn(canvas, pass)
      val kinds = for (format <- HdrPicture.colorFormats; samples <- HdrPicture.samplesOn(device.physical, format); scale <- ArraySeq(1.0, 0.7, 2.0))
        yield (samples, format, scale)
      for ((samples, format, scale) <- new Random(2).shuffle(kinds)) {
        canvas.take(canvas.make(samples, format, scale))
        val known = pass.colored.pipelines.size
        val shown = drawn(canvas, pass)
        assert(pass.colored.pipelines.size == known, s"a pipeline was made in the frame of $samples samples of $format")
        val fresh = scope(new DisplayCanvas("fresh", tone, windows, samples, format, scale))
        assert(shown == drawn(fresh, pass), s"$samples samples of $format, scale $scale")
      }
      canvas.take(canvas.make(samples = 4))
      assert(drawn(canvas, pass) == first)
    }
  }

  deviceTest("at a scale the picture has that many pixels and a window all of its own, which show the same but for edges") {
    withScope { scope =>
      val pass = scope(new TestDots(glsl))
      val canvas = scope(new DisplayCanvas("test", scope(new PlainTone(glsl)), windows))
      drawn(canvas, pass)
      val whole = canvas.shown.map(image => VulkanTestPixels.of(image.whole))
      for (scale <- ArraySeq(0.5, 0.9, 1.5, 2.0)) {
        canvas.take(canvas.make(samples = 4, scale = scale))
        drawn(canvas, pass)
        assert(canvas.areas(0).width == Math.round(64 * scale) && canvas.areas(1).x == canvas.areas(0).width && canvas.picture.height == Math.round(48 * scale))
        for ((image, exact) <- canvas.shown.zip(whole)) {
          val seen = VulkanTestPixels.of(image.whole)
          assert(seen.width == exact.width && seen.height == exact.height)
          val off = seen.all.map(at => Math.abs(seen.rgba(at.x, at.y)(1) - exact.rgba(at.x, at.y)(1))).sum.toDouble / seen.all.size
          val light = exact.all.map(at => exact.rgba(at.x, at.y)(1)).sum.toDouble / exact.all.size
          assert(light > 20 && off < 0.25 * light, s"scale $scale: off by $off of $light")
        }
      }
    }
  }

  deviceTest("with a border the windows show the same, seams included, and beyond them there is a picture; a viewpoint without it is drawn as before") {
    withScope { scope =>
      val pass = scope(new TestDots(glsl))
      val canvas = scope(new DisplayCanvas("test", scope(new PlainTone(glsl)), windows))
      for (scale <- ArraySeq(1.0, 0.7)) {
        canvas.take(canvas.make(samples = 1, scale = scale))
        val shown = drawn(canvas, pass).tail
        val images = canvas.images
        canvas.take(canvas.make(samples = 1, scale = scale, border = 10))
        val margin = Math.round(10 * scale).toInt
        assert(canvas.images.margin == margin && canvas.picture.width == images.picture.width + 2 * margin && canvas.picture.height == images.picture.height + 2 * margin)
        assert((canvas.images.shownWidth, canvas.images.shownHeight) == (images.picture.width, images.picture.height))
        assert(canvas.areas == images.areas.map(_.moved(margin, margin)))

        def beyond: Int = {
          val pixels = HdrTestPixels.of(canvas.picture)
          (0 until canvas.picture.width).count(x => pixels.nits(x, margin / 2).g > 0)
        }
        assert(drawn(canvas, pass, withBorder = false).tail == shown && beyond == 0)
        val bordered = drawn(canvas, pass).tail
        assert(beyond > 0)
        for ((before, after) <- shown.zip(bordered)) assert(before.zip(after).count(_ != _) < before.size / 100, s"scale $scale")
      }
      canvas.resize(100, 50)
      assert(canvas.picture.width == 84 && canvas.areas == ArraySeq(DisplayArea(7, 7, 70, 35)))
    }
  }

  deviceTest("what frames hide has its place in the picture while it is looked through, two windows or one that is cut, and what is shown stays where it was") {
    withScope { scope =>
      val canvas = scope(new DisplayCanvas("test", scope(new PlainTone(glsl)), windows, samples = 1, border = 10))
      val without = canvas.picture.width

      def monitors(gap: Double): Displays = Displays.row(2, width = 0.64, height = 0.48, distance = 0.7, gap = gap)
      def places(gap: Double): Seq[(Int, Int, Int, Int)] = canvas.look(Pga3dMotor.id, monitors(gap)).groups.map(group => (group.x, group.y, group.width, group.height))

      val shown = places(gap = 0)
      val images = canvas.images
      assert(canvas.picture.width == without && shown == Seq((0, 0, 74, 68), (74, 0, 50, 50)))
      // 5 pixels of the right window, whose pixels are the larger ones
      assert(places(gap = 0.081) == shown :+ (124, 0, 5, 50) && canvas.picture.width == without + 5)
      assert(images.picture.color.isClosed && canvas.areas == images.areas && canvas.images.shownWidth == images.shownWidth)
      val hiding = canvas.images
      assert(places(gap = 0.085).size == 3 && (canvas.images eq hiding))
      assert(places(gap = 1) == shown ++ Seq((124, 0, 10, 50), (134, 0, 10, 50)))

      canvas.take(canvas.make(samples = 1, border = 4))
      assert(canvas.picture.width == 104 + 8 + 8 && places(gap = 1).size == 4)
      canvas.resize(101, 48)
      assert(places(gap = 0.081).size == 3 && canvas.areas.size == 1)
      canvas.resize(DisplayArea.row(ArraySeq((10, 10), (10, 10), (10, 10))))
      assert(canvas.picture.width == 30 + 8)
      canvas.take(canvas.make(samples = 1))
      canvas.resize(windows)
      assert(places(gap = 1).size == 2 && canvas.picture.width == 104)
    }
  }

  deviceTest("the images of the last picture stay till the next one, black or not, whatever is made in between, which goes at once") {
    withScope { scope =>
      val pass = scope(new TestDots(glsl))
      val canvas = scope(new DisplayCanvas("test", scope(new PlainTone(glsl)), windows))
      canvas.resize(10, 10)
      assert(canvas.drawn == null)
      canvas.resize(windows)
      val shown = drawn(canvas, pass)
      val last = canvas.images
      canvas.resize(100, 50)
      val between = canvas.images
      canvas.take(canvas.make(samples = 1))
      assert((canvas.drawn eq last) && !last.picture.color.isClosed && between.picture.color.isClosed)
      assert(last.shown.map(image => VulkanTestPixels.of(image.whole).bytes.toSeq) == shown.tail)
      device.queue.run("black")(canvas.blank(_))
      assert((canvas.drawn eq canvas.images) && last.picture.color.isClosed)
    }
  }

  deviceTest("a monitor that stands before the next one hides what is between them from one side, and from the other it is seen") {
    withScope { scope =>
      val canvas = scope(new DisplayCanvas("test", scope(new PlainTone(glsl)), windows, samples = 1, border = 10))
      def screen(x: Double, z: Double): Pga3dRectangle = Pga3dRectangle(Pga3dPoint(x, 0, z), halfRight = Pga3dVector(-0.32, 0, 0), halfUp = Pga3dVector(0, 0.24, 0))
      def groups(headX: Double): Int = canvas.look(Pga3dMotor.id, Displays(ArraySeq(screen(0.33, z = 0.7), screen(-0.33, z = 0.4)), head = Pga3dPoint(headX, 0, 0))).groups.size
      assert(groups(headX = 0.1) > 2 && groups(headX = -0.05) == 2)
    }
  }

  deviceTest("what frames hide is for the tone on the screen of the window to the left of them") {
    withScope { scope =>
      val told = new ToldTone(scope(new PlainTone(glsl)))
      val canvas = scope(new DisplayCanvas("test", told, DisplayArea.row(ArraySeq.fill(3)((40, 30))), samples = 1, border = 10))
      val screens = ArraySeq(1.0, 1.1, 1.2).map(gamma => Screen(gamma = gamma))
      canvas.screens = screens
      val viewpoint = canvas.look(Pga3dMotor.id, Displays.row(3, width = 0.4, height = 0.3, distance = 0.5, turn = 0.5, gap = 0.05))
      device.queue.run("canvas") { list =>
        canvas.begin(list)
        canvas.finish(list, viewpoint)
      }
      assert(told.screens == screens ++ screens.take(2))
    }
  }

  deviceTest("windows that changed while images were made have their own sizes in them; the images before are closed, those a list draws into too") {
    withScope { scope =>
      val pass = scope(new TestDots(glsl))
      val canvas = scope(new DisplayCanvas("test", scope(new PlainTone(glsl)), windows))
      val made = canvas.make(samples = 1, packed)
      canvas.resize(100, 50)
      val resized = canvas.images
      canvas.take(made)
      assert(made.picture.color.isClosed && resized.picture.color.isClosed && canvas.images.windows == ArraySeq(DisplayArea(0, 0, 100, 50)))
      assert(canvas.picture.samples == 1 && canvas.picture.colorFormat == packed && canvas.picture.width == 100)
    }
  }

  deviceTest("refused by name, and the canvas is as it was: a scale or a border out of bounds, samples the card has not, another format, no memory") {
    withScope { scope =>
      val canvas = scope(new DisplayCanvas("test", scope(new PlainTone(glsl)), windows))
      val before = canvas.images
      val alive = device.lifetimes.live.size
      for (scale <- ArraySeq(0.2, 2.1, Double.NaN))
        assert(intercept[IllegalArgumentException](canvas.make(samples = 4, scale = scale)).getMessage.startsWith(s"test: $scale pixels of the picture for one of a window"))
      for (border <- ArraySeq(-1, 257))
        assert(intercept[IllegalArgumentException](canvas.make(samples = 4, border = border)).getMessage.startsWith(s"test: a border of $border pixels"))
      assert(intercept[VulkanException](canvas.make(samples = 64)).getMessage.contains("64 samples"))
      assert(intercept[IllegalArgumentException](canvas.make(samples = 4, VulkanFormat.Rgba8)).getMessage.contains("Rgba8"))
      assert((canvas.images eq before) && !before.picture.color.isClosed && device.lifetimes.live.size == alive)
    }
  }

  deviceTest("a hundred changes leave nothing behind but pipelines") {
    withScope { scope =>
      val pass = scope(new TestDots(glsl))
      val canvas = scope(new DisplayCanvas("test", scope(new PlainTone(glsl)), windows))

      def turn(i: Int): Unit = {
        canvas.take(canvas.make(samples = if (i % 2 == 0) 1 else 4, HdrPicture.colorFormats(i / 2 % 2), scale = if (i % 3 == 0) 0.5 else 1))
        drawn(canvas, pass)
      }
      def left(): (Int, Long, Int) = {
        device.queue.flush().await()
        device.lifetimes.collect()
        (device.lifetimes.live.size, device.allocator.heaps.map(_.ownBytes).sum, device.lifetimes.waitingCount)
      }

      for (i <- 0 to 11) turn(i)
      val before = left()
      for (i <- 12 to 119) turn(i)
      assert(left() == before)
    }
  }
}
