package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** A forest of ten thousand trees with versions, chosen by their error. */
class SceneDisplaysSuite extends SceneSuite {
  private val forestSide = 100

  private lazy val tree: Model = SwitchShapes.tree()

  private def plant(scene: Scene, at: Pga3dVector): SceneNode = {
    val random = new Random(2)
    scene.add(scene.load(tree), FlatArray.from(ArraySeq.tabulate(forestSide * forestSide) { i =>
      val place = Pga3dVector(5 * (i % forestSide - forestSide / 2) + random.between(-2.0, 2.0), random.between(-1.0, 1.0), 5 * (i / forestSide) + random.between(-2.0, 2.0))
      val turn = random.nextDouble() * Math.PI
      Placement(Pga3dTranslator.addVector(at + place).geometric(Pga3dRotor(Math.cos(turn), 0, Math.sin(turn), 0)), scale = random.between(0.6, 1.5))
    }))
  }

  /** @param band so wide a one has many trees in the middle of a switch */
  private def withForest[T](environment: Environment = daylight, at: Pga3dVector = Pga3dVector(0, 0, 0), band: Double = 0.5)
                           (body: Scene => T)(using VulkanDevice): T = {
    withScene(environment, new LodByError(pixels = 1, band)) { scene =>
      plant(scene, at)
      body(scene)
    }
  }

  /** a wall of `parts` monitors side by side before the eye, `pixels` wide in all */
  private def wall(eye: Pga3dPoint, parts: Int, pixels: Int, height: Int): Viewpoint = {
    val halfUp = Pga3dVector(0, 0.3, 0)
    val halfRight = Pga3dVector(-0.3 * pixels / height / parts, 0, 0)
    Viewpoint(eye, ArraySeq.tabulate(parts) { i =>
      val screen = Pga3dRectangle(eye + Pga3dVector(0.05, 0.02, 0.5) + halfRight * (2 * i + 1 - parts), halfRight, halfUp)
      ViewGroup(Camera.through(screen, eye), x = i * pixels / parts, y = 0, width = pixels / parts, height)
    })
  }

  /** of a display */
  private def size(using VulkanDevice): (width: Int, height: Int) = if (isSoftware) (320, 200) else (640, 400)

  displaysTest("two runs are equal bit for bit, and with another scene of the same things too") {
    val eye = Pga3dPoint(0.3, 1.7, 4)
    val (width, height) = size
    val viewpoint = TestCameras.cockpit(Pga3dTranslator.addVector(eye.toVectorUnsafe).toMotor, width, height)
    val pictures = for (run <- ArraySeq(1, 2)) yield withForest() { scene =>
      val first = drawn(scene, viewpoint)
      for (_ <- 0 until 5) requireEqual(first, drawn(scene, viewpoint), "again")
      first
    }
    requireEqual(pictures(0), pictures(1), "another scene")
  }

  deviceTest("the samples and the band change from frame to frame while others are in flight: each frame is that of a scene that has known no other") {
    val (width, height) = size
    val viewpoint = forestView(width, height)
    val settings = for (samples <- ArraySeq(4, 1, 8, 2) if (device.physical.passSamples & samples) != 0; band <- ArraySeq(0.5, 0.0, 0.1)) yield (samples, band)
    val alone = settings.map((samples, band) => withForest(band = band)(drawn(_, viewpoint, samples)))
    assert(differing(alone(0), alone(1)).nonEmpty && differing(alone(1), alone(2)).nonEmpty)
    val lods = new LodByError(pixels = 1)
    withScene(daylight, lods) { scene =>
      plant(scene, Pga3dVector(0, 0, 0))
      withScope { scope =>
        val pictures = settings.map((samples, _) => scope(new HdrPicture("test", width, height, samples = samples)))
        pictures.foreach(picture => scene.prepare(picture.colorOverDepth.targets))
        for (_ <- 0 until 2; (picture, (_, band)) <- pictures.zip(settings)) {
          lods.band = band
          device.queue.run("test/settings")(draw(_, scene, viewpoint, picture))
        }
        for (((picture, one), setting) <- pictures.zip(alone).zip(settings)) requireEqual(HdrTestPixels.of(picture), one, s"samples and band $setting")
      }
    }
  }

  deviceTest("a band of 0 leaves nothing in the lists of switching, and they are filled again after it; a number that is none is refused by name") {
    val viewpoint = forestView(640, 400)
    val lods = new LodByError(pixels = 1)
    withScene(daylight, lods) { scene =>
      plant(scene, Pga3dVector(0, 0, 0))
      withPicture(viewpoint) { picture =>
        withScope { scope =>
          val switching = for (band <- ArraySeq(0.5, 0.0, 0.5)) yield {
            lods.band = band
            var readback: CulledReadback | Null = null
            device.queue.run("test/switching") { list =>
              val seen = scene.select(list, viewpoint)
              readback = new CulledReadback(scope, list, seen, scene.prepass(list, seen, picture), CullView.ofDisplays(viewpoint))
            }
            readback.nn.await().rows.filter(_.isSwitching).flatMap(_.shown(device.has(VulkanFeature.DrawIndirectCount))).map(_.instanceCount).sum
          }
          assert(switching(0) > 50 && switching(1) == 0 && switching(2) == switching(0), switching)
        }
      }
      for ((wrong, name) <- ArraySeq((-0.1, "-0.1"), (Double.NaN, "NaN"))) {
        lods.band = wrong
        assert(intercept[IllegalArgumentException](drawn(scene, viewpoint)).getMessage.contains(s"the band of a LodByError is 0 or more, not $name"))
      }
    }
  }

  displaysTest("one picture by three displays is that by one: they show the same versions, share their switches and agree at the seams") {
    withForest() { scene =>
      val eye = Pga3dPoint(0.3, 1.7, 4)
      val whole = drawn(scene, wall(eye, parts = 1, pixels = 1200, height = 400)).save("forest")
      val parts = drawn(scene, wall(eye, parts = 3, pixels = 1200, height = 400))
      val far = differing(whole, parts).filter { (x, y) =>
        val (a, b) = (whole.nits(x, y), parts.nits(x, y))
        Math.abs(a.g - b.g) > 0.02 * Math.max(a.g, b.g)
      }
      val atSeams = far.filter((x, _) => Math.abs(x - 400) <= 2 || Math.abs(x - 800) <= 2)
      info(f"${differing(whole, parts).size} pixels of ${1200 * 400} differ, ${far.size} by more than 2 %%, ${atSeams.size} of them at the seams")
      assert(far.size < 1200 * 400 / 500 && atSeams.size < 10 * 400 / 100)

      val otherVersions = withScene(daylight, new LodByError(pixels = 4)) { coarser =>
        plant(coarser, Pga3dVector(0, 0, 0))
        differing(whole, drawn(coarser, wall(eye, parts = 1, pixels = 1200, height = 400))).size
      }
      assert(otherVersions > 1200 * 400 / 50, "the picture tells versions apart")
      val switchingAtOnce = withForest(band = 0)(hard => differing(whole, drawn(hard, wall(eye, parts = 1, pixels = 1200, height = 400))).size)
      assert(switchingAtOnce > 1200 * 400 / 100, "the picture tells a switch")
    }
  }

  deviceTest("no hole after the prepass: where only what glows and a sky as bright are seen, no pixel is darker") {
    val bright = Radiance(glow, glow, glow)
    val allBright = new PlainEnvironment(bright, bright, DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))
    withForest(allBright) { scene =>
      for (root <- scene.roots; node <- TestParts.withDescendants(root); part <- node.parts) {
        scene.change(part.material, part.material.value.copy(baseColor = LinearColor.black, emission = LinearColor(2 * glow, 2 * glow, 2 * glow)))
      }
      val seen = drawn(scene, forestView(width = 1280, height = 800))
      assert(seen.all.forall((x, y) => seen.nits(x, y).r > glow * 0.999))
      assert(seen.all.count((x, y) => seen.nits(x, y).r > 1.9 * glow) > 1280 * 800 / 5)
    }
  }

  private def forestView(width: Int, height: Int): Viewpoint = looking(Pga3dPoint(0.3, 1.7, 4), width, height)

  deviceTest("a forest 1e6 m from zero is the one near it, and does not tremble when the eye moves by millimetres") {
    val far = Pga3dVector(1_000_000, 0, -700_000)
    val eyes = ArraySeq.tabulate(4)(i => Pga3dPoint(0.25 + i / 1024.0, 1.75, 4))
    val near = withForest()(scene => eyes.map(eye => drawn(scene, looking(eye, 640, 400))))
    withForest(at = far) { scene =>
      for ((eye, i) <- eyes.zipWithIndex) {
        val seen = drawn(scene, looking(eye + far, 640, 400))
        val different = differing(seen, near(i))
        val apart = different.count((x, y) => Math.abs(seen.nits(x, y).g - near(i).nits(x, y).g) > 0.02 * near(i).nits(x, y).g)
        info(s"${different.size} pixels differ, $apart by more than 2 %")
        assert(apart < 640 * 400 / 1000)
      }
    }
  }
}
