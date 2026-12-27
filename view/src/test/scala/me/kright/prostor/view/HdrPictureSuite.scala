package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.TestCameras.*
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuSampler, GpuStruct, GpuTexture, Pad}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Random

final case class RebuiltPixel(view: GpuView, x: Float, y: Float, depth: GpuTexture, nearest: GpuSampler) derives GpuStruct

class HdrPictureSuite extends GlslDeviceSuite {
  private val samplesOfPixel = ArraySeq(1, 4)
  /** where a dot is seen */
  private type Spot = (layer: Int, x: Int, y: Int)

  private def drawn(viewpoint: Viewpoint, picture: HdrPicture, dots: ArraySeq[Dot])(using VulkanDevice): Unit = withScope { scope =>
    val program = scope(new TestDots(glsl))
    device.queue.run("test/dots") { list =>
      program.draw(list, picture, picture.cleared, viewpoint, dots)
      picture.resolve(list)
    }
  }

  private def pixelOf(viewpoint: Viewpoint, picture: HdrPicture, x: Int, y: Int, layer: Int = 0)(using VulkanDevice): SeenPixel = withScope { scope =>
    val asked = new Array[HdrPixel](1)
    device.queue.run("test/pixel")(list => asked(0) = scope(picture.pixel(list, viewpoint, x, y, layer)))
    asked(0).await()
  }

  /** the pixels `place` is seen in, all cameras of all groups; none where one of them has it near the edge of a pixel or of its display */
  private def spotsOf(viewpoint: Viewpoint, place: Pga3dPoint): Seq[Spot] = {
    val spots = for (group <- viewpoint.groups; (camera, layer) <- group.cameras.zipWithIndex) yield {
      val seen = pictured(camera, place, viewpoint.origin)
      val (x, y) = (seen.x * group.width, seen.y * group.height)
      val isOutside = seen.z <= 0 || seen.z >= 1 || x < -2 || y < -2 || x > group.width + 2 || y > group.height + 2
      val isInside = !isOutside && x > 0 && y > 0 && x < group.width && y < group.height &&
        Math.hypot(x - Math.floor(x) - 0.5, y - Math.floor(y) - 0.5) < 0.25
      (isClear = isOutside || isInside, spot = Option.when(isInside)((layer = layer, x = group.x + x.toInt, y = group.y + y.toInt)))
    }
    if (spots.forall(_.isClear)) spots.flatMap(_.spot) else Seq.empty
  }

  for ((name, viewpoint) <- ArraySeq(
    "of a cockpit of three monitors 100 km from zero" -> cockpit(pose(new Random(21), 1e5), width = 256, height = 144),
    "in both layers of a headset" -> headset(width = 256, height = 280))) {
    displaysTest(s"a point is drawn into the pixel that `towards` names, into no other, and `pixel` finds it there, on every display $name") {
      val random = new Random(22)
      val places = mutable.ArrayBuffer[Pga3dPoint]()
      val expected = mutable.HashMap[Spot, Int]()
      while (places.size < 600) {
        val group = viewpoint.groups(random.nextInt(viewpoint.groups.size))
        val camera = group.cameras(random.nextInt(group.cameras.size))
        val x = (random.nextInt(group.width) + random.between(0.4, 0.6)) / group.width
        val y = (random.nextInt(group.height) + random.between(0.4, 0.6)) / group.height
        val place = camera.eye + camera.towards(x, y) * Math.pow(10, random.between(-0.5, 3.5))
        val spots = spotsOf(viewpoint, place)
        if (spots.nonEmpty && !spots.exists(expected.contains)) {
          places += place
          for (spot <- spots) expected(spot) = places.size
        }
      }
      withScope { scope =>
        val picture = scope(new HdrPicture("test", viewpoint.groups.map(group => group.x + group.width).max, viewpoint.groups(0).height,
          layers = viewpoint.groups(0).cameras.size, samples = 1))
        picture.exposure = 1.0 / 16
        drawn(viewpoint, picture, ArraySeq.tabulate(places.size)(i => Dot(places(i), radius = 0.7, Dot.gray(i + 1))))
        for (layer <- 0 until picture.layers) {
          val seen = HdrTestPixels.of(picture, layer)
          for ((x, y) <- seen.all) {
            assert(seen.nits(x, y) == Dot.gray(expected.getOrElse((layer = layer, x = x, y = y), 0)), s"at $x, $y of the layer $layer")
          }
        }
        for ((spot, number) <- expected.take(40)) {
          val asked = pixelOf(viewpoint, picture, spot.x, spot.y, spot.layer)
          assert((asked.place.nn - places(number - 1)).norm < 0.01 * asked.distance, s"$spot")
        }
      }
    }
  }

  deviceTest("depth alone, then colorOverDepth: what the first pass has put in front hides the rest, a place that both have is drawn by Equal") {
    withScope { scope =>
      val program = scope(new TestDots(glsl))
      val camera = Camera(pose(new Random(23), 1e4), fovY = 1.0, aspect = 1.0)
      val equal = VulkanPipelineState(depthCompare = VulkanCompare.Equal, depthWrite = false)
      for (samples <- samplesOfPixel) {
        val picture = scope(new HdrPicture("test", width = 64, height = 64, samples = samples))
        picture.exposure = 1.0 / 16
        val viewpoint = Viewpoint(camera, picture)
        def dot(x: Double, distance: Double, nits: Double): Dot = Dot(camera.eye + camera.towards(x, 0.5) * distance, radius = 10, Dot.gray(nits))

        val near = dot(0.25, 5, nits = 100)
        val behind = dot(0.25, 6, nits = 200)
        val alone = dot(0.75, 700, nits = 300)
        device.queue.run("test/first")(program.draw(_, picture, picture.cleared, viewpoint, ArraySeq(dot(0.5, 1, nits = 900))))
        device.queue.run("test/two") { list =>
          program.draw(list, picture, picture.depthOnly, viewpoint, ArraySeq(behind, near, alone))
          program.draw(list, picture, picture.colorOverDepth, viewpoint, ArraySeq(near, behind), equal)
          program.draw(list, picture, picture.kept, viewpoint, ArraySeq(alone), equal)
          picture.resolve(list)
        }
        val seen = HdrTestPixels.of(picture)
        assert(seen.nits(16, 32) == near.nits)
        assert(seen.nits(48, 32) == alone.nits)
        assert(seen.nits(32, 32) == Dot.gray(0))
      }
    }
  }

  deviceTest("a place is rebuilt from the depth as doubles have it, from 0.11 m to 1e6 m: by `placeAt` and by `pixel`") {
    val random = new Random(24)
    val camera = TestCameras.camera(random, limit = 1e5).copy(near = 0.1)
    val (columns, rows, step) = (20, 12, 16)
    val spots = ArraySeq.tabulate(columns * rows)(i => (x = i % columns * step + step / 2, y = i / columns * step + step / 2))
    val distances = spots.indices.map(i => 0.11 * Math.pow(1e6 / 0.11, i.toDouble / (spots.size - 1)))
    withScope { scope =>
      val nearest = device.samplers(VulkanSamplerInfo(filter = VulkanFilter.Nearest))
      for (samples <- samplesOfPixel) {
        val picture = scope(new HdrPicture("test", width = columns * step, height = rows * step, samples = samples))
        val viewpoint = Viewpoint(camera, picture)
        val fromEye = spots.zip(distances).map((spot, distance) =>
          camera.towards((spot.x + 0.5) / picture.width, (spot.y + 0.5) / picture.height) * distance)
        drawn(viewpoint, picture, fromEye.map(v => Dot(camera.eye + v, radius = 6, Dot.gray(1))))
        device.queue.run("test/depth")(picture.resolveDepth)

        val view = GpuView(viewpoint.groups(0), layer = 0, viewpoint.origin, picture.scale)
        val inputs = spots.map(spot => RebuiltPixel(view, spot.x + 0.5f, spot.y + 0.5f, picture.resolvedDepth.whole.texture, nearest))
        val pixel = "vec2(from.x, from.y)"
        val depth = s"texelFetch(sampler2D(textures[from.depth], samplers[from.nearest]), ivec2($pixel), 0).r"
        val table = new GlslPiece("table", ArraySeq.empty, VulkanTable.glsl)
        val rebuilt = answers(inputs, s"vec4(placeAt(from.view, $pixel, $depth), 0.0)", ViewGlsl.views, table)
        val errors = rebuilt.zip(fromEye).map((answer, v) => (answer.xyz - (camera.eye + v - viewpoint.origin)).norm / v.norm)
        info(s"$samples samples: ${errors.max} of the distance")
        assert(errors.max < 1e-6)

        for (i <- spots.indices by 40) {
          val asked = pixelOf(viewpoint, picture, spots(i).x, spots(i).y)
          assert((asked.place.nn - (camera.eye + fromEye(i))).norm < 1e-6 * fromEye(i).norm)
          assert(Math.abs(asked.distance / fromEye(i).norm - 1) < 1e-6)
        }
      }
    }
  }

  deviceTest("a grey of 1000 cd/m2 is stored as 1000 x exposure / 64 and read back equal at three exposures, by `pixel` of either layer too") {
    withScope { scope =>
      for (samples <- samplesOfPixel; viewpoint <- ArraySeq(headset(width = 32, height = 32)); ev <- ArraySeq(3, 9, 15)) {
        val picture = scope(new HdrPicture("test", width = 32, height = 32, layers = 2, samples = samples))
        picture.exposure = Exposure.ofEv100(ev)
        val ahead = Pga3dPoint(0, 1.7, -20)
        drawn(viewpoint, picture, ArraySeq(Dot(ahead, radius = 8, Dot.gray(1000))))
        for ((camera, layer) <- viewpoint.groups(0).cameras.zipWithIndex) {
          val spot = pictured(camera, ahead)
          val grey = pixelOf(viewpoint, picture, (spot.x * 32).toInt, (spot.y * 32).toInt, layer)
          assert(Math.abs(grey.radiance.r / 1000 - 1) < 1.0 / 2048 && grey.radiance == Dot.gray(grey.radiance.r), s"EV $ev, $samples samples")
          assert(Math.abs(grey.place.nn.z + 20) < 1e-4)
          val stored = HdrTestPixels.of(picture, layer).texel((spot.x * 32).toInt, (spot.y * 32).toInt, channel = 0)
          assert(Math.abs(stored / (1000 * Exposure.ofEv100(ev) / 64) - 1) < 1.0 / 2048)
        }
        assert(pixelOf(viewpoint, picture, 0, 0) == SeenPixel(Radiance(0, 0, 0), Double.PositiveInfinity, null))
      }
    }
  }

  deviceTest("a pixel is null until its list is done; of an edge it is the average of colours and, where the device tells it, the farthest depth") {
    withScope { scope =>
      val program = scope(new TestDots(glsl))
      val picture = scope(new HdrPicture("test", width = 64, height = 64))
      val camera = Camera(pose(new Random(25), 100), fovY = 1.0, aspect = 1.0)
      val viewpoint = Viewpoint(camera, picture)
      val asked = mutable.ArrayBuffer[HdrPixel]()
      val list = device.queue.record("test/list") { list =>
        program.draw(list, picture, picture.cleared, viewpoint, ArraySeq(Dot(camera.eye + camera.towards(0.5, 0.5) * 3, radius = 20, Dot.gray(1000))))
        for (x <- 0 until 64) asked += scope(picture.pixel(list, viewpoint, x, y = 32))
      }
      assert(asked.forall(_.ready == null))
      device.queue.submit(list).await()
      val seen = asked.map(_.ready.nn)
      val shares = seen.map(_.radiance.r / 1000)
      assert(shares.head == 0 && seen.head.isBackground && Math.abs(shares(32) - 1) < 1e-3 && !seen(32).isBackground)
      val edges = seen.filter(pixel => pixel.radiance.r > 1 && pixel.radiance.r < 999)
      assert(edges.nonEmpty)
      if (device.has(VulkanFeature.DepthResolveMinMax)) assert(edges.forall(_.isBackground))
    }
  }

  deviceTest("a window that changes its size gets another picture, while a list draws into the old one; pipelines stay") {
    withScope { scope =>
      val program = scope(new TestDots(glsl))
      val camera = Camera(pose(new Random(26), 100), fovY = 1.0, aspect = 2.0)
      val dot = Dot(camera.eye + camera.towards(0.5, 0.5) * 3, radius = 4, Dot.gray(500))
      val pipelines = ArraySeq((128, 64), (200, 100), (64, 32)).map { (width, height) =>
        val picture = new HdrPicture("test", width, height)
        val viewpoint = Viewpoint(camera, picture)
        val pixels = new CloseableScope
        val asked = mutable.ArrayBuffer[HdrPixel]()
        device.queue.run("test/resized") { list =>
          program.draw(list, picture, picture.cleared, viewpoint, ArraySeq(dot))
          asked += pixels(picture.pixel(list, viewpoint, width / 2, height / 2))
        }
        val pipeline = program.colored.pipeline(VulkanPipelineState(), picture.cleared)
        picture.close()
        assert(Math.abs(asked(0).await().radiance.r / 500 - 1) < 1e-3)
        pixels.close()
        pipeline
      }
      assert(pipelines.forall(_ eq pipelines(0)))
      assert(program.colored.pipeline(VulkanPipelineState(), HdrPicture.formats()) eq pipelines(0))
    }
  }

  deviceTest("refused by name: a rectangle outside of the picture, more cameras than layers, a pixel of no group, an exposure of nothing") {
    withScope { scope =>
      val picture = scope(new HdrPicture("main", width = 100, height = 50, samples = 1))
      val camera = Camera(pose(new Random(27), 100), fovY = 1.0, aspect = 2.0)
      def refusal(run: VulkanCommandList => Unit): String = intercept[IllegalArgumentException](device.queue.run("test/refused")(run(_))).getMessage.nn

      val outside = Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, x = 50, y = 0, width = 51, height = 50)))
      assert(refusal(outside.groups(0).write(_, outside.origin, picture)).contains("the rectangle 51x50 at 50, 0 is not inside main of 100x50"))
      val eyes = Viewpoint(camera.eye, ArraySeq(ViewGroup(ArraySeq(camera, camera), x = 0, y = 0, width = 100, height = 50)))
      assert(refusal(eyes.groups(0).write(_, eyes.origin, picture)).contains("a ViewGroup of 2 cameras for main of 1 layers"))
      val half = Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, x = 0, y = 0, width = 50, height = 50)))
      assert(refusal(picture.pixel(_, half, x = 50, y = 0)).contains("no group of the viewpoint has the pixel 50, 0: 50x50 at 0, 0"))
      assert(refusal(picture.pixel(_, half, x = 0, y = 0, layer = 1)).contains("the layer 1 of 1"))
      for (wrong <- ArraySeq(0.0, -1.0, Double.NaN, Double.PositiveInfinity)) {
        assert(intercept[IllegalArgumentException](picture.exposure = wrong).getMessage.nn.contains(s"main: an exposure of $wrong"))
      }
    }
  }
}
