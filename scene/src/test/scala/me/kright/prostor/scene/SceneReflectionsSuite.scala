package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{HdrPicture, HdrTestPixels}
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import scala.collection.immutable.ArraySeq
import scala.util.Random

class SceneReflectionsSuite extends SceneSuite {
  private val even = MaterialSlot("even", Map.empty, Map.empty)
  private val pane = Material("pane", transmission = 0.8, roughness = 0.1, doubleSided = true)
  private val viewpoint = looking(Pga3dPoint(0, 0, 0), 320, 160)

  private def withReflections[T](nits: Double)(body: Scene => T)(using VulkanDevice): T = withScope { scope =>
    body(scope(new Scene(glsl, dark, HdrPicture.formats(), new OneVersion(0), ArraySeq.empty, small, reflections = new EvenReflections(nits))))
  }

  private def drawnBy(scene: Scene, hasReflections: Boolean, hasMirrors: Boolean = false)(using VulkanDevice): HdrTestPixels = withPicture(viewpoint) { picture =>
    scene.prepare(picture.colorOverDepth.targets)
    device.queue.run("test/reflections") { list =>
      val seen = scene.select(list, viewpoint)
      if (hasReflections) seen.reflections = GpuUntypedAddress(list.write(Tiled(0)).bits)
      if (hasMirrors) scene.mirrors.draw(list, seen, picture)()
      val draws = scene.prepass(list, seen, picture)
      scene.opaque(list, draws)
      scene.blended(list, draws)
      picture.resolve(list)
    }
    HdrTestPixels.of(picture)
  }

  deviceTest("what is traced has the reflections of its scene where a list has them, both sides of what is opaque and the fronts of glass") {
    withReflections(nits = 10_000) { scene =>
      val metal = pane.copy(name = "metal", transmission = 0, metallic = 1)
      val things = ArraySeq(
        (pane.copy(slot = even), 0.0, true), (pane.copy(slot = even), Math.PI, false), (pane, 0.0, false),
        (metal.copy(slot = even), 0.0, true), (metal.copy(slot = even), Math.PI, true), (metal, 0.0, false))
      val wall = TestShapes.wall(0.9)
      for (((material, yaw, _), i) <- things.zipWithIndex) scene.add(scene.load(Model(wall, material)), Placement.at(i - 2.5, 0, 5, yaw = yaw))

      val seen = drawnBy(scene, hasReflections = true)
      val pixels = pixelsOfMetre(160, 5, fovY = 0.8)
      val nits = things.indices.map(i => seen.nits((160 - (i - 2.5) * pixels).toInt, 80).r)
      assert(nits.map(_ > 300) == things.map(_._3) && nits.zip(things).forall((nits, thing) => thing._3 || nits == 0), s"$nits")
      val without = drawnBy(scene, hasReflections = false)
      assert(without.all.forall((x, y) => without.nits(x, y).r == 0))
    }
  }

  deviceTest("panes of two sides that are drawn by two calls each are one behind another as they were") {
    withReflections(nits = 0) { scene =>
      val random = new Random(3)
      for (i <- 0 until 40) {
        val glass = pane.copy(name = s"pane $i", slot = even, emission = LinearColor(random.between(0.0, glow), random.between(0.0, glow), random.between(0.0, glow)))
        val placement = Placement.at(random.between(-3.0, 3.0), random.between(-1.5, 1.5), random.between(4.0, 12.0), yaw = random.between(0.0, 2 * Math.PI))
        scene.add(scene.load(Model(TestShapes.wall(1.5), glass)), placement)
      }
      val whole = drawnBy(scene, hasReflections = false)
      requireEqual(drawnBy(scene, hasReflections = true), whole, "by two calls")
      assert(whole.all.count((x, y) => whole.nits(x, y).r > 0) > 5000)
    }
  }

  deviceTest("a mirror of few pixels has reflections, one of many a picture, and at the edge it does not go to and fro") {
    withReflections(nits = 10_000) { scene =>
      val pixels = Math.pow(pixelsOfMetre(160, 4, fovY = 0.8), 2)
      scene.mirrors.choice = MirrorsByPixels(least = pixels, band = 1.5)
      val glass = scene.add(scene.load(Model(TestShapes.wall(1), MirrorMaterial(Material("silver", baseColor = LinearColor.white)))), ahead(4))

      def isByCamera(share: Double, hasReflections: Boolean = true): Boolean = {
        scene.move(glass, ahead(4 / Math.sqrt(share)).pose)
        val nits = drawnBy(scene, hasReflections, hasMirrors = true).nits(160, 80).r
        assert(nits == 0 || nits > 9000, s"$nits at $share")
        assert(scene.mirrors.views.size == (if (nits == 0) 1 else 0), s"$share")
        nits == 0
      }
      assert(ArraySeq(0.5, 0.95, 0.7, 0.95, 1.1, 0.95, 0.7, 0.95, 0.6, 0.95).map(isByCamera(_)) ==
        ArraySeq(false, false, false, false, true, true, true, true, false, false))
      assert(isByCamera(0.1, hasReflections = false), "nothing else shows the world")
      scene.mirrors.fade = MirrorFade(gone = 1000, whole = 1000)
      drawnBy(scene, hasReflections = false, hasMirrors = true)
      assert(scene.mirrors.views.isEmpty && isByCamera(1.1), "with reflections the choice alone says what is small")
      scene.mirrors.fade = MirrorFade.none
      scene.mirrors.choice = MirrorsByCamera
      assert(isByCamera(0.1))
      scene.mirrors.choice = MirrorsByRays
      assert(!isByCamera(2))
    }
  }

  deviceTest("each glass of a model that stands many times has a choice of its own") {
    withReflections(nits = 10_000) { scene =>
      val glass = Node("glass", Placement.id, ArraySeq(MeshPart(TestShapes.wall(1), MirrorMaterial(Material("silver")))), ArraySeq.empty)
      val places = FlatArray.from(ArraySeq(ahead(4, x = -1), ahead(8, x = 1), ahead(4, x = 1.5)))
      scene.mirrors.choice = MirrorsByPixels(least = Math.pow(pixelsOfMetre(160, 6, fovY = 0.8), 2), band = 1)
      scene.add(scene.load(new Model(glass, ArraySeq.empty)), places)
      drawnBy(scene, hasReflections = true, hasMirrors = true)
      assert(scene.mirrors.views.map(_.glass.rectangle.center.x).toSet == Set(-1.0, 1.5))
    }
  }
}
