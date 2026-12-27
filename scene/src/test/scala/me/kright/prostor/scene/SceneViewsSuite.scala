package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.{HdrPicture, HdrTestPixels, Viewpoint}
import me.kright.prostor.importer.{ImportSettings, MeshShapes, ModelImport}
import me.kright.prostor.model.*
import me.kright.prostor.scene.SceneView.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Numbers of scenes in which they are known. */
class SceneViewsSuite extends SceneSuite {
  private val eye = Pga3dPoint(0, 0, 0)
  private val (width, height) = (96, 64)
  private val straight = looking(eye, width, height)
  private val middle = (x = width / 2 + 3, y = height / 2 + 2)
  private val shown = VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8))

  private def viewsAt(scene: Scene): SceneViews = {
    scene.views.prepare(ArraySeq(shown))
    scene.views
  }

  /** as the light leaves the picture, and the numbers of a view over it */
  private def seen(scene: Scene, view: SceneView, viewpoint: Viewpoint = straight, samples: Int = 4)(using VulkanDevice): (light: HdrTestPixels, numbers: ViewTestPixels) = {
    withPicture(viewpoint, samples) { picture =>
      scene.prepare(picture.colorOverDepth.targets)
      val views = viewsAt(scene)
      record(scene, view, viewpoint, picture, views)
      (light = HdrTestPixels.of(picture), numbers = ViewTestPixels.of(views.numbers.nn))
    }
  }

  private def record(scene: Scene, view: SceneView, viewpoint: Viewpoint, picture: HdrPicture, views: SceneViews)(using VulkanDevice): Unit = {
    device.queue.run("test/view") { list =>
      val seen = scene.select(list, viewpoint)
      val draws = scene.prepass(list, seen, picture)
      scene.opaque(list, draws)
      scene.blended(list, draws)
      views.draw(list, draws, view)
      picture.resolve(list)
    }
  }

  private def add(scene: Scene, mesh: Mesh, material: Material, places: Placement*): SceneNode = scene.add(scene.load(Model(mesh, material)), FlatArray.from(places))

  /** its images as a scene takes them */
  private def prepared(material: Material): Material = ModelImport.prepare(Model(TestShapes.wall(1), material), _.run(), ImportSettings(compress = false)).root.parts.head.material

  private def numberAt(numbers: ViewTestPixels, at: (x: Int, y: Int) = middle): ArraySeq[Double] = ArraySeq.tabulate(4)(numbers(at.x, at.y, _))

  private def requireNear(found: ArraySeq[Double], expected: ArraySeq[Double], within: Double, what: String): Unit =
    for (i <- expected.indices) assert(Math.abs(found(i) - expected(i)) <= within, s"$what: $found, and it is $expected")

  for (samples <- ArraySeq(1, 4); skipsCovered <- ArraySeq(false, true)) {
    deviceTest(s"light is worked out once for what is solid and once for each pane and marking over it, and layers are all that lie there; $samples samples, covered ones ${if (skipsCovered) "skipped" else "drawn"}") {
      withScene(dark, new OneVersion(0)) { scene =>
        scene.skipsCovered = skipsCovered
        add(scene, TestShapes.wall(4), glowing("wall"), ahead(10), ahead(12), ahead(14))
        val glass = Material("glass", MaterialState.Blended, doubleSided = true, opacity = 0.2)
        add(scene, TestShapes.wall(2), glass, ahead(6), ahead(7), ahead(13))
        assert(numberAt(seen(scene, Overdraw, samples = samples).numbers).head == 3)
        // nobody promises that what is behind the walls is in the lists of the frame
        val layers = numberAt(seen(scene, Layers, samples = samples).numbers).head
        assert(if (skipsCovered) layers >= 3 && layers <= 6 else layers == 6, layers)
        assert(numberAt(seen(scene, Overdraw, samples = samples).numbers, (x = 1, y = 1)) == ArraySeq(0.0, 0.0, 0.0, 0.0))
      }
    }
  }

  deviceTest("the pixels of a triangle, of one that is many pictures large and of one that is less than a pixel, and of one that goes behind the eye") {
    if (!device.has(VulkanFeature.Barycentrics)) cancel(s"$device has no `${VulkanFeature.Barycentrics.vulkanName}`")
    withScene(dark, new OneVersion(0)) { scene =>
      val distance = 10.0
      for ((side, cells) <- ArraySeq((400.0, 1), (20.0, 4), (20.0, 40), (20.0, 200)); state <- ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5))) {
        val node = add(scene, TestShapes.wall(side, cells = cells), glowing("wall", state), ahead(distance))
        val metre = pixelsOfMetre(height, distance, fovY = 0.8)
        val expected = Math.clamp(Math.log(0.5 * Math.pow(side / cells * metre, 2)) / Math.log(2), -16.0, 16.0)
        requireNear(numberAt(seen(scene, Triangles).numbers), ArraySeq(expected, 0, 0, 1), 0.02, s"$cells cells of $side m, $state")
        scene.remove(node)
      }
      val floor = Placement(Pga3dTranslator.addVector(Pga3dVector(0, -1, 0)).geometric(Pga3dRotor.rotation(Pga3dVector(0, 0, -1), Pga3dVector(0, 1, 0))))
      add(scene, TestShapes.wall(100), glowing("floor").copy(doubleSided = true), floor)
      requireNear(numberAt(seen(scene, Triangles).numbers, (x = 40, y = height - 4)), ArraySeq(0, 1, 0, 1), 0, "a floor under the eye")
    }
  }

  for (samples <- ArraySeq(1, 4, 8)) {
    deviceTest(s"a version is told by its number in the mesh, whatever stands before it in the pool, and a switch by its share; $samples samples") {
      if ((device.physical.passSamples & samples) == 0) cancel(s"$device does not draw with $samples samples")
      val rule = new OneVersion(0)
      withScene(dark, rule) { scene =>
        val wall = TestShapes.wall(20)
        val indices = wall.indices.size
        for (count <- ArraySeq(3, 1, 4, 1, 2, 2); error <- ArraySeq(0.0, 0.1)) {
          val mesh = MeshShapes.withLods(wall, ArraySeq.tabulate(count)(i => MeshLod(0, indices, error * i))*)
          val node = add(scene, mesh, glowing(s"$count versions"), ahead(10))
          for (eighths <- 0 to 8 * (count - 1) by 3) {
            rule.wanted = eighths / 8.0
            val whole = eighths / 8
            val expected = whole + Math.floor(eighths % 8 * samples / 8.0 + 0.5) / samples
            requireNear(numberAt(seen(scene, Versions, samples = samples).numbers), ArraySeq(expected, 0, 0, 1), 1e-3, s"$eighths eighths among $count")
          }
          for (version <- 0 until count + 1) {
            scene.fixVersion(node, version)
            val expected = Math.min(version, count - 1).toDouble
            requireNear(numberAt(seen(scene, Versions, samples = samples).numbers), ArraySeq(expected, 0, 0, 1), 0, s"version $version alone of $count")
          }
          scene.show(node, isShown = false)
        }
      }
    }
  }

  deviceTest("of a mesh whose finest versions are not loaded the version is told that is drawn in their place") {
    withScene(dark, new OneVersion(0)) { scene =>
      val ball = LeveledShapes.ball()
      val node = add(scene, LeveledShapes.from(2, ball), glowing("ball"), ahead(4))
      for (version <- ball.lods.indices) {
        scene.fixVersion(node, version)
        requireNear(numberAt(seen(scene, Versions).numbers), ArraySeq(Math.max(version, 2), 0, 0, 1), 0, s"version $version of ${ball.lods.size}")
      }
    }
  }

  deviceTest("a thing that goes at its end keeps the number of its version and has it in the samples that are left") {
    withScene(dark, new OneVersion(1)) { scene =>
      val wall = TestShapes.wall(4)
      val mesh = MeshShapes.withLods(wall, ArraySeq.tabulate(3)(i => MeshLod(0, wall.indices.size, 0.1 * i))*)
      val node = add(scene, mesh, glowing("wall"), ahead(20))
      def ending(end: Double): ArraySeq[Double] = {
        scene.lod(node, NodeLod(end = end, band = 0.5))
        numberAt(seen(scene, Versions).numbers)
      }
      requireNear(ending(100), ArraySeq(1, 0, 0, 1), 0, "far from its end")
      val going = ArraySeq.tabulate(40)(i => ending(14 + 0.7 * i))
      for (number <- going) assert(number(0) == number(3), number)
      assert(going.map(_(3)).toSet == Set(0.0, 0.25, 0.5, 0.75, 1.0))
    }
  }

  deviceTest("a normal is that of the world after the map") {
    withScene(dark, new OneVersion(0)) { scene =>
      val turn = 0.4
      val turned = Placement.at(0, 0, 10, turn)
      val node = add(scene, TestShapes.wall(8), glowing("plain"), turned)
      val normal = turned.pose.sandwich(Pga3dVector(0, 0, -1))
      def coded(vector: Pga3dVector): ArraySeq[Double] = ArraySeq(0.5 * vector.x + 0.5, 0.5 * vector.y + 0.5, 0.5 * vector.z + 0.5, 1)
      requireNear(numberAt(seen(scene, Normals).numbers), coded(normal), 1e-3, "without a map")
      scene.remove(node)

      // 0.6 along u, which goes along -x of the wall
      add(scene, TestShapes.wall(8), glowing("mapped").copy(normalMap = TestShapes.plain("leaning", red = 204, green = 128, blue = 230)), turned)
      val leaning = turned.pose.sandwich(Pga3dVector(-0.6, 0, -0.8))
      requireNear(numberAt(seen(scene, Normals).numbers), coded(leaning), 5e-3, "with a map")
    }
  }

  deviceTest("texels a metre are those of the map of the colour, and there may be none") {
    withScene(dark, new OneVersion(0)) { scene =>
      val image = RawImage("map", 256, 64)((_, _) => 0xffffffff)
      val mapped = prepared(glowing("mapped").copy(baseColorMap = TestParts.texture(image)))
      val node = add(scene, TestShapes.wall(8, tiles = 5), mapped, Placement.at(0, 0, 10, 0.7))
      val perMetre = 5 * Math.sqrt(256.0 * 64) / 8
      requireNear(numberAt(seen(scene, Texels).numbers), ArraySeq(Math.log(perMetre) / Math.log(2), 0, 0, 1), 0.02, "a map")
      scene.remove(node)
      add(scene, TestShapes.wall(8), glowing("plain"), ahead(10))
      requireNear(numberAt(seen(scene, Texels).numbers), ArraySeq(0, 0, 1, 1), 0, "no map")
    }
  }

  deviceTest("the draws are those of the light: holes, switches and what a type moves cover the same samples, and the light stays as it was") {
    val rule = new SomeSwitching
    withScene(dark, rule, TestTypes.waving) { scene =>
      val random = new Random(3)
      val leaves = prepared(glowing("leaves", MaterialState.CutOut(0.5)).copy(baseColorMap = StreetShapes.leaves, doubleSided = true))
      val crown = SwitchShapes.crown(random, 200, Pga3dVector(2, 2, 2), leaf = 0.6, versions = 3, error = 0.05)
      def somewhere(count: Int): Seq[Placement] = Seq.fill(count)(TestScenes.at(random.between(-8.0, 8.0), random.between(-5.0, 5.0), random.between(8.0, 40.0)))
      add(scene, crown, leaves, somewhere(12)*)
      add(scene, MeshShapes.sphere(8), glowing("balls"), somewhere(20)*)
      val waving = Material("waving", baseColor = LinearColor.black, slot = MaterialSlot("waving", Map("metres" -> 0.3), Map.empty))
      add(scene, TestShapes.sphere(color = LinearColor.white, rings = 12), waving, somewhere(10)*)
      val viewpoint = looking(eye, 320, 200)
      rule.share = 0.5
      val before = drawn(scene, viewpoint)
      val (light, numbers) = seen(scene, Overdraw, viewpoint)
      requireEqual(before, light, "the light with a view and without")
      val covered = light.all.map((x, y) => (light.nits(x, y).g / glow, numbers(x, y, 0)))
      assert(covered.count((share, _) => share > 0.1 && share < 0.9) > 500)
      for ((share, number) <- covered) assert(Math.abs(share - number) < 1e-3)
      for (view <- SceneView.values if view != Layers && view != Overdraw && scene.views.refusal(view) == null) {
        val ofView = seen(scene, view, viewpoint).numbers
        for ((x, y) <- ofView.all) assert(Math.abs(ofView(x, y, 3) - numbers(x, y, 0)) < 1e-3, s"$view at $x, $y")
      }
    }
  }

  deviceTest("a marking and glass are told of where they hide over half of what is behind") {
    withScene(dark, new OneVersion(0)) { scene =>
      add(scene, TestShapes.wall(20), glowing("wall"), ahead(10))
      def turned(material: Material): ArraySeq[Double] = {
        val node = add(scene, TestShapes.wall(8), material, Placement.at(0, 0, 8, 0.3))
        val number = numberAt(seen(scene, Normals).numbers)
        scene.remove(node)
        number
      }
      val ofWall = ArraySeq(0.5, 0.5, 0.0, 1.0)
      requireNear(turned(Material("thin", MaterialState.Blended, opacity = 0.3)), ofWall, 1e-3, "thin")
      requireNear(turned(Material("pane", MaterialState.Blended, transmission = 0.9)), ofWall, 1e-3, "a pane")
      val dense = turned(Material("dense", MaterialState.Blended, opacity = 0.8))
      assert(Math.abs(dense(0) - 0.5) > 0.1 && dense(3) == 1, dense)
    }
  }

  deviceTest("numbers are painted in the colours of their view, and those between two in a mixture") {
    withScene(dark, new OneVersion(0)) { scene =>
      add(scene, TestShapes.wall(4), glowing("wall"), ahead(10))
      add(scene, TestShapes.wall(2), Material("glass", MaterialState.Blended, opacity = 0.2), ahead(6), ahead(7))
      withPicture(straight) { picture =>
        withScope { scope =>
          val image = scope(new VulkanImage(VulkanImageInfo("test/shown", VulkanFormat.Rgba8, width, height, target = true)))
          val over = new VulkanRenderPass("test/over", ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(1f, 1f, 1f, 1f))))
          val views = viewsAt(scene)
          def painted(view: SceneView, opacity: Double = 1): Seq[Int] = {
            record(scene, view, straight, picture, views)
            device.queue.run("test/paint")(views.paint(_, over, opacity = opacity))
            VulkanTestPixels.of(image.whole).rgba(middle.x, middle.y).take(3)
          }
          def bytes(share: Double, stops: ViewStop*): Seq[Int] = {
            val (from, to) = (stops.head, stops.last)
            Seq((from.red, to.red), (from.green, to.green), (from.blue, to.blue)).map((a, b) => Math.round(255 * (a + share * (b - a))).toInt)
          }
          def isNear(a: Seq[Int], b: Seq[Int]): Boolean = a.zip(b).forall((x, y) => Math.abs(x - y) <= 1)

          val overdrawn = painted(Overdraw)
          assert(isNear(overdrawn, bytes(0.5, Overdraw.stops(2), Overdraw.stops(3))), s"three times: $overdrawn")
          val told = for (number <- ArraySeq(-1, 0, 3, 8, 20)) yield ArraySeq(0, 8, 16).map(Overdraw.colorOf(number).rgba >> _ & 0xff)
          assert(told(0) == told(1) && told(1) == bytes(0, Overdraw.stops(0)) && isNear(told(2), overdrawn) && told(3) == bytes(0, Overdraw.stops(4)) && told(3) == told(4), told)
          assert(isNear(painted(Overdraw, opacity = 0.5), overdrawn.map(byte => (byte + 255) / 2)))
          assert(isNear(painted(Versions), bytes(0, Versions.stops(0))))
          assert(isNear(painted(Normals), Seq(128, 128, 0)))
        }
      }
    }
  }

  deviceTest("a type and a kind of picture that come after `prepare` have their views, and without it a view is refused") {
    withScene(dark, new OneVersion(0), TestTypes.waving) { scene =>
      add(scene, TestShapes.wall(4), glowing("wall"), ahead(10))
      withPicture(straight) { picture =>
        val message = intercept[IllegalStateException](record(scene, Overdraw, straight, picture, scene.views)).getMessage.nn
        assert(message.contains("prepare"), message)
      }
      viewsAt(scene)
      add(scene, TestShapes.wall(2), Material("waving", slot = MaterialSlot("waving", Map("metres" -> 0.1), Map.empty)), ahead(8))
      assert(numberAt(seen(scene, Overdraw, samples = 1).numbers).head == 1)
      assert(numberAt(seen(scene, Overdraw).numbers).head == 1)
    }
  }

  deviceTest("the draws of another list are refused") {
    withScene(dark, new OneVersion(0)) { scene =>
      add(scene, TestShapes.wall(4), glowing("wall"), ahead(10))
      withPicture(straight) { picture =>
        val views = viewsAt(scene)
        var draws: SceneDraws | Null = null
        device.queue.run("test/first")(list => draws = scene.prepass(list, scene.select(list, straight), picture))
        val message = intercept[IllegalStateException](device.queue.run("test/second")(views.draw(_, draws.nn, Overdraw))).getMessage.nn
        assert(message.contains("test/second") && message.contains("another list"), message)
      }
    }
  }

  deviceTest("what cannot be told has a reason, and the rest is there") {
    withScope { scope =>
      given lacking: VulkanDevice = scope(new VulkanDevice(device.physical.instance, VulkanNeeds(without = Set(VulkanFeature.Barycentrics)), device.physical))
      withScene(dark, new OneVersion(0)) { scene =>
        val views = scene.views
        assert(views.refusal(Triangles).nn.contains(VulkanFeature.Barycentrics.vulkanName))
        assert(views.refusal(SunMaps) != null && views.refusal(Lamps) != null)
        add(scene, TestShapes.wall(4), glowing("wall"), ahead(10))
        assert(numberAt(seen(scene, Overdraw)(using lacking).numbers).head == 1)
        assert(intercept[IllegalArgumentException](seen(scene, Triangles)(using lacking)).getMessage.nn.contains(VulkanFeature.Barycentrics.vulkanName))
      }(using lacking)
    }
  }
}
