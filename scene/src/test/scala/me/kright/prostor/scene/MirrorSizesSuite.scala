package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}
import me.kright.prostor.model.{LinearColor, Material, Model, Placement}
import me.kright.prostor.view.HdrTestPixels
import me.kright.prostor.vulkan.{VulkanDevice, VulkanImage}

import scala.collection.immutable.ArraySeq

/** How many pixels the picture of a mirror has, and how small a glass has none. */
class MirrorSizesSuite extends SceneSuite {
  private val zero = Pga3dPoint(0, 0, 0)
  private val side = 0.2
  private val silver = MirrorMaterial(Material("silver", baseColor = LinearColor(0.8, 0.8, 0.8)))
  private val dusty = silver.copy(name = "dusty", metallic = 0.95)
  private val viewpoint = looking(zero, 400, 400)

  /** the distance at which a glass of [[side]] takes so many pixels of a side */
  private def distanceOf(pixels: Double): Double = pixelsOfMetre(400, 1, fovY = 0.8) * side / pixels

  /** a red room is behind the viewer, blue sky is above it */
  private def withRoom[T](body: Scene => T)(using VulkanDevice): T = withScene(daylight, new OneVersion(0)) { scene =>
    val red = Material("red", baseColor = LinearColor(0.8, 0.05, 0.05))
    scene.add(scene.load(Model(TestShapes.wall(60), red)), Placement.at(0, 0, -20, yaw = Math.PI))
    body(scene)
  }

  private def middle(pixels: HdrTestPixels): Double = pixels.nits(200, 200).r

  deviceTest("the longest side of a picture takes pixels from the largest glass alone") {
    withRoom { scene =>
      scene.add(scene.load(Model(TestShapes.wall(side), silver)), ahead(distanceOf(200), x = -0.1))
      scene.add(scene.load(Model(TestShapes.wall(side), silver)), ahead(distanceOf(60), x = 0.4))
      def sides(longestSide: Int): Seq[(Int, Int)] = {
        scene.mirrors.longestSide = longestSide
        drawnWithMirrors(scene, viewpoint, room = 2)
        scene.mirrors.views.map(view => (view.width, view.height)).toSeq
      }

      val free = sides(Int.MaxValue)
      assert(free(0)._2 > 240 && free(1)._2 > 70)
      val capped = sides(100)
      assert(Math.max(capped(0)._1, capped(0)._2) == 100 && capped(1) == free(1), s"$free, $capped")
      assert(Math.abs(capped(0)._1.toDouble / capped(0)._2 - free(0)._1.toDouble / free(0)._2) < 0.02)
      assert(sides(Int.MaxValue) == free)
    }
  }

  private val glasses = ArraySeq[(name: String, material: Material, turn: Pga3dRotor | Null)](
    (name = "flat", material = silver, turn = null),
    (name = "a ball", material = MirrorMaterial(silver, radius = 1.2), turn = null),
    (name = "turned", material = silver, turn = Pga3dRotor.rotation(Pga3dVector(0, 0, -1), Pga3dVector(0.2, 0.1, -1).normalizedByNorm)))

  for (glass <- glasses) deviceTest(s"while a glass draws nearer the sky in it gives way to the world without a step, and as long as it is small it has no picture: ${glass.name}") {
    withRoom { scene =>
      val node = scene.add(scene.load(Model(TestShapes.wall(side), glass.material)), ahead(1))
      scene.mirrors.turn(node, glass.turn, clearance = 0.01)
      val sizes = Iterator.iterate(12.0)(_ * 1.03).takeWhile(_ < 48).to(ArraySeq)

      def shownWith(fade: MirrorFade, name: String): ArraySeq[Double] = {
        scene.mirrors.fade = fade
        for (pixels <- sizes) yield {
          scene.move(node, ahead(distanceOf(pixels)).pose)
          val seen = middle(drawnWithMirrors(scene, viewpoint))
          assert(scene.mirrors.views.size == (if (pixels > fade.gone) 1 else 0), s"$name at $pixels pixels")
          seen
        }
      }

      val world = shownWith(MirrorFade.none, "always")
      val sky = shownWith(MirrorFade(gone = 1000, whole = 1000), "never")
      val faded = shownWith(MirrorFade(gone = 16, whole = 32), "faded")
      val cut = shownWith(MirrorFade(gone = 24, whole = 24), "cut")

      val whole = Math.abs(world.last - sky.head)
      def largestStep(nits: ArraySeq[Double]): Double = nits.zip(nits.tail).map((a, b) => Math.abs(a - b)).max / whole
      info(f"the world ${world.last}%.0f cd/m2, the sky ${sky.head}%.0f; largest step of a frame, of the difference: faded ${largestStep(faded)}%.3f, cut ${largestStep(cut)}%.3f, always ${largestStep(world)}%.3f")
      assert(whole > 0.2 * world.last && largestStep(faded) < 0.08 && largestStep(cut) > 0.9)
      for (i <- sizes.indices) {
        if (sizes(i) <= 16) assert(faded(i) == sky(i), s"${sizes(i)}")
        if (sizes(i) >= 32.01) assert(faded(i) == world(i), s"${sizes(i)}")
      }
    }
  }

  for ((name, material, step) <- ArraySeq(("clean", silver, 0.05), ("with 5 % of dust", dusty, 0.15))) {
    deviceTest(s"where a picture begins to give way the step is under $step, aslant too, and where it is gone there is none: $name") {
      withScene(daylight, new OneVersion(0)) { scene =>
        val around = Material("around", baseColor = LinearColor(0.05, 0.02, 0.02), doubleSided = true)
        scene.add(scene.load(Model(TestShapes.sphere(rings = 32), around)), Placement.at(0, 0, 0, scale = 30))
        val node = scene.add(scene.load(Model(TestShapes.wall(side), material)), ahead(1))
        for (yaw <- ArraySeq(0.0, 0.5, 1.0, 1.3)) {
          scene.move(node, Placement.at(0, 0, 1, yaw = yaw))
          def nits(fade: MirrorFade): Double = {
            scene.mirrors.fade = fade
            middle(drawnWithMirrors(scene, viewpoint))
          }
          nits(MirrorFade(gone = 0, whole = 1000))
          val pixels = 1000 * scene.mirrors.views(0).share
          val whole = nits(MirrorFade(gone = 0, whole = pixels))
          val begins = nits(MirrorFade(gone = 0, whole = 1.001 * pixels))
          val ends = nits(MirrorFade(gone = 0.999 * pixels, whole = 2 * pixels))
          val gone = nits(MirrorFade(gone = pixels, whole = 2 * pixels))
          info(f"yaw $yaw: whole $whole%.1f cd/m2, begins $begins%.1f, ends $ends%.1f, gone $gone%.1f")
          assert(Math.abs(begins - whole) < step * Math.abs(gone - whole) && Math.abs(ends - gone) < 0.01 * Math.abs(gone - whole))
        }
      }
    }
  }

  deviceTest("across a bezel a glass gives way evenly") {
    withRoom { scene =>
      val monitors = TestMirrors.monitors(320, 180)
      val node = scene.add(scene.load(Model(TestShapes.wall(side), silver)), ahead(3))
      scene.mirrors.fade = MirrorFade(gone = 0, whole = 100)
      val shares = for (i <- 0 to 80) yield {
        val angle = 0.2 + 0.006 * i
        scene.move(node, Placement.at(-3 * Math.sin(angle), 0, 3 * Math.cos(angle), yaw = -angle))
        drawnWithMirrors(scene, monitors)
        scene.mirrors.views(0).share
      }
      val largestStep = shares.zip(shares.tail).map((a, b) => Math.abs(a - b)).max
      info(f"${shares.min}%.3f to ${shares.max}%.3f, largest step of a frame $largestStep%.4f")
      assert(largestStep < 0.01)
    }
  }

  deviceTest("while a glass moves, and while its limits are changed, the image of the pictures is the same one") {
    withRoom { scene =>
      val node = scene.add(scene.load(Model(TestShapes.wall(side), silver)), ahead(distanceOf(200)))
      def imageOf(): VulkanImage = {
        drawnWithMirrors(scene, viewpoint)
        device.lifetimes.live.collect { case image: VulkanImage if image.label == "scene/mirrors" && !image.isClosed => image }.toSeq.last
      }
      val first = imageOf()
      for (i <- 0 until 20) {
        scene.move(node, ahead(distanceOf(200 - 8 * i)).pose)
        scene.mirrors.longestSide = 200 - 5 * i
        scene.mirrors.fade = MirrorFade(gone = i, whole = 2 * i)
        assert(imageOf() eq first)
      }
    }
  }
}
