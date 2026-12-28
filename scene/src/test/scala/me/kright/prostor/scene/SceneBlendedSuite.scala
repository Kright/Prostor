package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Glass and films of a whole scene. */
class SceneBlendedSuite extends SceneSuite {
  private val zero = Pga3dPoint(0, 0, 0)

  private def film(name: String, color: LinearColor, opacity: Double = 0.5): Material = {
    glowing(name, color = color).copy(state = MaterialState.Blended, opacity = opacity, doubleSided = true)
  }

  private val red = film("red", LinearColor(1, 0, 0))
  private val green = film("green", LinearColor(0, 1, 0))

  private def add(scene: Scene, mesh: Mesh, material: Material, at: Placement): SceneNode = scene.add(scene.load(Model(mesh, material)), at)

  /** films and glass of all buckets, in several nodes, about `around` */
  private def fill(scene: Scene, random: Random, around: Pga3dPoint, count: Int): ArraySeq[SceneNode] = {
    val tint = TestTypes.tintedSlot(0.2, 0.9, 0.4, TestShapes.plain("tint", 255, 255, 255))
    val meshes = ArraySeq(TestShapes.wall(2), MeshShapes.terrain(cells = 260, minX = -1, minZ = -1, side = 2, (x, z) => 0.2 * Math.sin(3 * x)))
    ArraySeq.fill(count) {
      val color = LinearColor(random.nextDouble(), random.nextDouble(), random.nextDouble())
      val material = Material("pane", if (random.nextBoolean()) MaterialState.Blended else MaterialState.Opaque, doubleSided = random.nextInt(3) > 0,
        baseColor = color, opacity = 0.6, transmission = random.nextInt(3) / 2.0, roughness = 0.3, slot = if (random.nextBoolean()) tint else null)
      val towards = TestCameras.vector(random, 1).normalizedByNorm * random.between(2.0, 9.0)
      add(scene, meshes(random.nextInt(2)), material, Placement(Pga3dTranslator.addVector((around + towards).toVectorUnsafe).geometric(TestCameras.rotor(random))))
    }
  }

  for (samples <- ArraySeq(1, 4)) displaysTest(s"glass before glass on three displays is what draws of each from far to near make of it, $samples samples a pixel") {
    withScene(daylight, new OneVersion(0), TestTypes.tinted) { scene =>
      withDraws(daylight, TestTypes.tinted) { draws =>
        val eye = Pga3dPoint(1e5 + 0.3, 1.7, -7e4)
        val nodes = fill(scene, new Random(5), eye, count = 120)
        val places = ArraySeq.tabulate(20)(i => Placement(Pga3dTranslator.addVector(eye.toVectorUnsafe + Pga3dVector(0.4 * (i % 5) - 0.8, 0.1 * (i % 3), 2 + 0.35 * i)).toMotor))
        scene.add(scene.load(Model(TestShapes.wall(0.7), red)), FlatArray.from(places))
        assert(nodes.map(_.parts(0).bucket).distinct.size > 6)
        val viewpoint = TestCameras.cockpit(Pga3dTranslator.addVector(eye.toVectorUnsafe).toMotor, width = 320, height = 200)
        val seen = drawn(scene, viewpoint, samples).save(s"glass-$samples")
        requireEqual(seen, plain(draws, scene, viewpoint, samples), "added")
        nodes.take(10).foreach(scene.show(_, isShown = false))
        nodes.slice(10, 15).foreach(scene.remove)
        scene.move(nodes(20), Placement(Pga3dTranslator.addVector(eye.toVectorUnsafe + Pga3dVector(0, 0, 3)).toMotor))
        val fewer = drawn(scene, viewpoint, samples)
        nodes.take(10).foreach(scene.remove)
        requireEqual(fewer, plain(draws, scene, viewpoint, samples), "ten are hidden, five removed, one moved")
        assert(differing(seen, fewer).size > 1000)
      }
    }
  }

  deviceTest("two displays agree at their seam on which of two films is before the other, though by depth they would not") {
    withScene(dark, new OneVersion(0)) { scene =>
      val halfUp = Pga3dVector(0, 0.3, 0)
      // the right one is turned to the eye by 60 degrees
      val left = Pga3dRectangle(Pga3dPoint(0.3, 0, 0.5), Pga3dVector(-0.3, 0, 0), halfUp)
      val turned = Pga3dVector(-0.5, 0, -0.87) * 0.3
      val right = Pga3dRectangle(Pga3dPoint(0, 0, 0.5) + turned, turned, halfUp)
      val viewpoint = Viewpoint(zero, ArraySeq(left, right).zipWithIndex.map((screen, i) => ViewGroup(Camera.through(screen, zero), 200 * i, 0, 200, 200)))
      val (aside, straight) = (Pga3dPoint(-2.7, 0, 3), Pga3dPoint(0.5, 0, 3.8))
      assert((aside - zero).norm > (straight - zero).norm && aside.z < straight.z)

      add(scene, TestShapes.wall(8), red, Placement(Pga3dTranslator.addVector(aside.toVectorUnsafe).toMotor))
      add(scene, TestShapes.wall(8), green, Placement(Pga3dTranslator.addVector(straight.toVectorUnsafe).toMotor))
      val seen = drawn(scene, viewpoint).save("seam")
      for (y <- 60 until 140; x <- ArraySeq(198, 199, 200, 201)) {
        val nits = seen.nits(x, y)
        assert(Math.abs(nits.g / glow - 0.5) < 0.01 && Math.abs(nits.r / glow - 0.25) < 0.01, s"$x, $y")
      }
    }
  }

  deviceTest("a mirror has an order from its own eye, in the list of the displays and with their versions; what only it sees, only it shows") {
    withScene(dark, new OneVersion(0)) { scene =>
      withScope { scope =>
        add(scene, TestShapes.wall(4), red, ahead(4))
        add(scene, TestShapes.wall(4), green, ahead(6))
        val blue = add(scene, TestShapes.wall(4), film("blue", LinearColor(0, 0, 1)), ahead(2))
        scene.seenIn(blue, ViewKind.Mirror)
        val glass = Pga3dRectangle(Pga3dPoint(0, 0, 10), Pga3dVector(-1, 0, 0), Pga3dVector(0, 1, 0))
        val eye = Pga3dPoint(0, 0, 20)
        val mirror = Camera.through(glass.copy(halfRight = -glass.halfRight), eye).copy(near = 10)
        val viewpoint = looking(zero, 32, 32)
        val (picture, mirrored) = (scope(new HdrPicture("test", 32, 32)), scope(new HdrPicture("mirror", 64, 48, samples = 1)))
        scene.prepare(mirrored.colorOverDepth.targets)
        device.queue.run("test/mirror") { list =>
          val seen = scene.select(list, viewpoint)
          val draws = scene.prepass(list, seen, picture)
          val ofMirror = scene.prepass(list, seen, mirrored, ArraySeq(ViewGroup(mirror, 40, 24, 24, 24)), ViewKind.Mirror)
          scene.opaque(list, ofMirror)
          scene.opaque(list, draws)
          scene.blended(list, draws)
          scene.blended(list, ofMirror)
          picture.resolve(list)
        }
        val (straight, reflected) = (HdrTestPixels.of(picture).nits(16, 16), HdrTestPixels.of(mirrored).nits(52, 36))
        for ((seen, first, second, third) <- ArraySeq((straight, straight.r, straight.g, 0.0), (reflected, reflected.g, reflected.r, 0.125))) {
          assert(Math.abs(first / glow - 0.5) < 0.01 && Math.abs(second / glow - 0.25) < 0.01 && Math.abs(seen.b / glow - third) < 0.01, seen)
        }
      }
    }
  }

  deviceTest("grey and coloured panes and a film that stand in any order are seen one through another") {
    if (!device.has(VulkanFeature.DualSourceBlend)) cancel(s"$device has no `${VulkanFeature.DualSourceBlend.vulkanName}`")
    withScene(dark, new OneVersion(0)) { scene =>
      def glass(name: String, color: LinearColor): Material = Material(name, transmission = 1, roughness = 0.1, specular = 0, doubleSided = true, baseColor = color)
      val (amber, grey, green) = (glass("amber", LinearColor(0.9, 0.4, 0.1)), glass("grey", LinearColor(0.5, 0.5, 0.5)), glass("green", LinearColor(0.3, 0.8, 0.4)))
      add(scene, TestShapes.wall(20), glowing("lamp"), ahead(12))
      val panes = ArraySeq(amber, grey, green, red).map(add(scene, TestShapes.wall(8), _, ahead(10)))
      for (order <- ArraySeq(0, 1, 2, 3).permutations) {
        for ((number, i) <- order.zipWithIndex) scene.move(panes(number), ahead(10.0 - 2 * i))
        val expected = order.foldLeft(ArraySeq(1.0, 1.0, 1.0)) { (light, number) =>
          val color = panes(number).parts(0).material.value.baseColor
          if (number == 3) ArraySeq(0.5 * light(0) + 0.5, 0.5 * light(1), 0.5 * light(2)) else ArraySeq(light(0) * color.r, light(1) * color.g, light(2) * color.b)
        }
        val seen = drawn(scene, looking(zero, 16, 16)).nits(8, 8)
        for ((a, b) <- ArraySeq(seen.r, seen.g, seen.b).lazyZip(expected)) assert(Math.abs(a / glow - b) < 3e-3, s"$order: $seen, not $expected")
      }
    }
  }

  deviceTest("two eyes of one headset see what each would see alone") {
    withScene(daylight, new OneVersion(0), TestTypes.tinted) { scene =>
      withDraws(daylight, TestTypes.tinted) { draws =>
        withScope { scope =>
          fill(scene, new Random(6), zero, count = 30)
          val eyes = ArraySeq(0.03, -0.03).map(x => Camera(Pga3dTranslator.addVector(Pga3dVector(x, 0, 0)).toMotor, fovY = 1.2, aspect = 1))
          val headset = Viewpoint(zero, ArraySeq(ViewGroup(eyes, 0, 0, 200, 200)))
          val picture = scope(new HdrPicture("headset", 200, 200, layers = 2))
          scene.prepare(picture.colorOverDepth.targets)
          device.queue.run("test/headset")(draw(_, scene, headset, picture))
          val seen = ArraySeq(0, 1).map(HdrTestPixels.of(picture, _))
          for ((eye, layer) <- eyes.zipWithIndex) {
            val alone = plain(draws, scene, Viewpoint(zero, ArraySeq(ViewGroup(eye, 0, 0, 200, 200))))
            val apart = differing(seen(layer), alone).size
            assert(apart < 200 * 200 / 100, s"$apart pixels of the eye $layer")
          }
          assert(differing(seen(0), seen(1)).size > 1000)
        }
      }
    }
  }

  deviceTest("a wall that becomes glass and a wall again: it lets through what is behind it and hides it again, and nothing is compiled") {
    withScene(dark, new OneVersion(0)) { scene =>
      val viewpoint = looking(zero, 16, 16)
      add(scene, TestShapes.wall(100), glowing("lamp"), ahead(20))
      val screen = add(scene, TestShapes.wall(100), glowing("screen", color = LinearColor(0.25, 0.25, 0.25)), ahead(10)).parts(0).material
      val solid = screen.value
      for (_ <- 0 until 2) {
        assert(Math.abs(drawn(scene, viewpoint).nits(8, 8).r / glow - 0.25) < 1e-3)
        scene.change(screen, solid.copy(state = MaterialState.Blended, opacity = 0.5))
        assert(Math.abs(drawn(scene, viewpoint).nits(8, 8).r / glow - (0.5 + 0.125)) < 2e-3)
        scene.change(screen, solid)
      }
    }
  }

  deviceTest("in the middle of a switch glass takes the nearer of two versions whole") {
    val rule = new OneVersion(0)
    withScene(daylight, rule) { scene =>
      withDraws(daylight) { draws =>
        val sphere = TestShapes.sphere(rings = 24)
        val coarse = MeshShapes.withLods(sphere, MeshLod(0, sphere.indices.size, 0), MeshLod(0, sphere.indices.size / 6 * 3, 0.5))
        add(scene, coarse, red, ahead(5))
        val viewpoint = looking(zero, 200, 200)
        val versions = ArraySeq(0, 1).map(lod => plain(draws, scene, viewpoint, lod = lod))
        assert(differing(versions(0), versions(1)).size > 1000)
        for ((wanted, shown) <- ArraySeq(0.3 -> 0, 0.7 -> 1)) {
          rule.wanted = wanted
          requireEqual(drawn(scene, viewpoint), versions(shown), s"$wanted")
        }
      }
    }
  }

  deviceTest("a scene without glass has no pass of it, and draws of another list are refused") {
    withScene(dark, new OneVersion(0)) { scene =>
      withScope { scope =>
        add(scene, TestShapes.wall(1), glowing("lamp"), ahead(5))
        val picture = scope(new HdrPicture("test", 16, 16))
        val viewpoint = looking(zero, 16, 16)

        def rows: Int = {
          device.queue.run("test/changes")(scene.select(_, viewpoint))
          val list = device.queue.record("test/rows")(draw(_, scene, viewpoint, picture))
          device.queue.submit(list)
          list.record.rowCount
        }

        val without = rows
        val pane = add(scene, TestShapes.wall(1), red, ahead(4))
        assert(rows == without + 2)
        scene.show(pane, isShown = false)
        assert(rows == without)

        val (first, second) = (device.queue.begin("test/first"), device.queue.begin("test/second"))
        val draws = scene.prepass(first, scene.select(first, viewpoint), picture)
        assert(intercept[IllegalStateException](scene.blended(second, draws)).getMessage ==
          "the list \"test/second\" draws what another list has culled, or one that is submitted or given up")
        second.close()
        first.close()
      }
    }
  }
}
