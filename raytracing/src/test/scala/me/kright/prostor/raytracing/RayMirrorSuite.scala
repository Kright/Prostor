package me.kright.prostor.raytracing

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.light.{MirroredRoad, TestNight}
import me.kright.prostor.model.{LinearColor, Material, SolidMesh}
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.scene.{MirrorAim, MirrorChoice, MirrorsByCamera, MirrorsByRays, Mist, SwitchShapes, TestShapes, ViewKind}
import me.kright.prostor.sky.{Clouds, CloudsDetail, CloudySky, Heavens, SkyEnvironment}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanDevice, VulkanRays}

import java.lang.foreign.Arena
import scala.util.Using

/** A flat mirror by rays against the same world drawn from behind the glass. */
class RayMirrorSuite extends GlslDeviceSuite, VulkanRays {
  private val sun = DirectionalLight(Pga3dVector(0.5, 0.6, 0.3).normalizedByNorm, Illuminance(60_000, 56_000, 50_000))
  private val day = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), sun)

  /** all structures are there */
  private def withRoad[T](environment: Environment, hasSun: Boolean, ev100: Double = 13, side: Double = 40)(body: (MirroredRoad, SceneRays) => T)(using VulkanDevice): T = withScope { scope =>
    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      val road = new MirroredRoad(scope, glsl, environment, hasSun, RayReflections, ev100, side)
      road.scene.add(road.scene.load(SwitchShapes.tree()), at(-3, -1.5, -14))
      road.stand(TestShapes.sphere(color = LinearColor(0.9, 0.2, 0.1)), Material("painted", roughness = 0.5), Pga3dVector(0, 1.4, -6), scale = 0.5)
      val rays = scope(new SceneRays(glsl, road.scene))
      for (_ <- 0 until 12) drawn(road, rays, 1, "rays-first")
      assert(rays.pending == 0)
      body(road, rays)
    }
  }

  private def drawn(road: MirroredRoad, rays: SceneRays, count: Int, name: String): HdrTestPixels = {
    rays.settings = RaySettings(perPixel = count)
    road.drawn(name, hasPictures = false, lampPixels = 0)((list, seen) => rays.follow(list, seen))
  }

  /** @param isExchanged left and right of `truth` are */
  private def stepsBetween(seen: HdrTestPixels, truth: HdrTestPixels, isOfGlass: (Int, Int) => Boolean = (_, _) => true, isExchanged: Boolean = true): (median: Double, mean: Double) = {
    def shown(pixels: HdrTestPixels, x: Int, y: Int, channel: Int): Double = 255 * SrgbCurve.fromLinear(Math.clamp(pixels.texel(x, y, channel) / HdrPicture.white, 0.0, 1.0))
    val steps = for ((x, y) <- seen.all if isOfGlass(x, y)) yield (0 until 3).map(channel => Math.abs(shown(seen, x, y, channel) - shown(truth, if (isExchanged) truth.width - 1 - x else x, y, channel))).max
    (median = steps.sorted.apply(steps.size / 2), mean = steps.sum / steps.size)
  }

  for ((name, environment, hasSun) <- Seq(("day", day, true), ("night", TestNight.clear, false), ("mist", new Mist, false))) {
    deviceTest(s"16 rays a pixel are what a camera behind the glass sees: $name") {
      withRoad(environment, hasSun) { (road, rays) =>
        val truth = road.truth(s"rays-$name-truth", lampPixels = 0)
        val seen = stepsBetween(drawn(road, rays, 16, s"rays-$name-rays"), truth)
        val sky = stepsBetween(drawn(road, rays, 0, s"rays-$name-sky"), truth)
        assert(seen.median < 3 && seen.mean < 5 && sky.mean > 20, s"$seen, the sky alone $sky")
      }
    }
  }

  deviceTest("a small glass that is aimed elsewhere than its mesh looks shows by rays and by its picture what a camera behind the turned glass sees, and nothing of the rim around it") {
    withRoad(day, hasSun = true, side = 1.2) { (road, rays) =>
      given Arena = Arena.ofAuto().nn
      val rim = for ((x, y, wide, high) <- Seq((0.62, 0.0, 0.04, 1.28), (-0.62, 0.0, 0.04, 1.28), (0.0, 0.62, 1.28, 0.04), (0.0, -0.62, 1.28, 0.04))) yield {
        val box = Pga3dAABB(Pga3dPoint(x - wide / 2, y - high / 2, -0.02), Pga3dPoint(x + wide / 2, y + high / 2, 0.1))
        road.stand(SolidMesh.box("rim", box), Material("rim", baseColor = LinearColor(0.9, 0.0, 0.0)), Pga3dVector(0, 0, 3))
      }
      // the truth is drawn without them, and so without their shadows
      (rim :+ road.glass).foreach(road.scene.seenIn(_, ViewKind.Display, ViewKind.Mirror, ViewKind.Ray))
      for (_ <- 0 until 12) drawn(road, rays, 1, "rays-first")
      val half = 0.96 * 0.6 / 3 / Math.tan(0.4) * 100
      def isOfGlass(x: Int, y: Int): Boolean = Math.max(Math.abs(x + 0.5 - 160), Math.abs(y + 0.5 - 100)) < half

      def seen(choice: MirrorChoice, name: String): HdrTestPixels = {
        road.scene.mirrors.choice = choice
        rays.settings = RaySettings(perPixel = 16)
        road.drawn(name, lampPixels = 0)((list, seen) => rays.follow(list, seen))
      }
      val choices = Seq("rays" -> MirrorsByRays, "camera" -> MirrorsByCamera)
      val notTurned = choices.map((name, choice) => seen(choice, s"rays-aimed-not-$name"))

      for (way <- Seq(Pga3dVector(0.15, 0, -1), Pga3dVector(-0.3, 0.1, -1))) {
        val turn = Pga3dRotor.rotation(Pga3dVector(0, 0, -1), way.normalizedByNorm)
        road.scene.mirrors.turn(road.glass, turn, clearance = 0.05)
        rim.foreach(road.scene.show(_, isShown = false))
        val truth = road.truth("rays-aimed-truth", lampPixels = 0, MirrorAim(turn, 0.05))
        rim.foreach(road.scene.show(_, isShown = true))
        for (((name, choice), straight) <- choices.zip(notTurned)) {
          val (aimed, without) = (stepsBetween(seen(choice, s"rays-aimed-$name"), truth, isOfGlass), stepsBetween(straight, truth, isOfGlass))
          info(s"$way by $name: $aimed, not turned $without")
          assert(aimed.median < 1 && aimed.mean < 2 && without.mean > 30)
        }
      }

      road.scene.mirrors.turn(road.glass, Pga3dRotor.id, clearance = 0.05)
      for (((name, choice), straight) <- choices.zip(notTurned)) {
        val difference = stepsBetween(seen(choice, s"rays-aimed-straight-$name"), straight, isOfGlass, isExchanged = false)
        info(s"a turn by nothing by $name: $difference")
        assert(difference.median < 0.1 && difference.mean < 0.5)
      }
    }
  }

  deviceTest("clouds in a mirror, by rays and by its picture, are those behind the glass") {
    withScope { scope =>
      val sky = scope(new SkyEnvironment(glsl))
      sky.heavens = Heavens(sun = Pga3dVector(0.5, 0.6, 0.5).normalizedByNorm)
      val cloudy = scope(new CloudySky(sky, glsl, CloudsDetail(side = 1024)))
      withRoad(cloudy, hasSun = true, ev100 = 15.5) { (road, rays) =>
        val truth = road.truth("clouds-mirror-truth", lampPixels = 0)
        val byRays = stepsBetween(drawn(road, rays, 16, "clouds-mirror-rays"), truth)
        cloudy.clouds = Clouds.none
        val clear = stepsBetween(drawn(road, rays, 16, "clouds-mirror-none"), truth)
        cloudy.clouds = Clouds()
        rays.settings = RaySettings(perPixel = 0)
        val byCamera = stepsBetween(road.drawn("clouds-mirror-camera", lampPixels = 0)(), truth)
        assert(byRays.median < 3 && byRays.mean < 5 && byCamera.median < 3 && byCamera.mean < 5 && clear.mean > 15, s"rays $byRays, camera $byCamera, no clouds $clear")
      }
    }
  }

  deviceTest("a lens in a mirror gives as much light as its lamp has, by one ray a pixel too") {
    withRoad(TestNight.clear, hasSun = false) { (road, rays) =>
      val lens = Pga3dPoint(4, 2, 6 + 8)
      val along = lens.toVectorUnsafe.normalizedByNorm
      val at = TestCameras.pictured(road.viewpoint.groups(0).cameras(0), lens)
      val shares = for (count <- Seq(1, 2, 4, 16)) yield {
        val seen = drawn(road, rays, count, s"rays-lens-$count")
        val nits = (for (dx <- -4 to 4; dy <- -4 to 4) yield seen.nits((at.x * seen.width).toInt + dx, (at.y * seen.height).toInt + dy).r).sum
        val steradians = Math.pow(2 * Math.tan(0.4) / seen.height, 2) * Math.pow(along.z, 3)
        nits * steradians / (MirroredRoad.candela(along) / lens.toVectorUnsafe.normSquare)
      }
      assert(shares.forall(share => Math.abs(share - 1) < 0.1), s"$shares")
    }
  }
}
