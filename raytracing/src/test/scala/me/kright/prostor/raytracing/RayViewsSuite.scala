package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{Environment, HdrPicture, HdrTestPixels}
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** Rays counted, and their light alone, where both are known. */
class RayViewsSuite extends SceneSuite, VulkanRays {
  private val silver = Material("silver", baseColor = LinearColor.white, metallic = 1, roughness = 0.1)
  private val side = 100
  private val viewpoint = looking(Pga3dPoint(0, 0, 0), side, side)

  private def withTraced(environment: Environment = dark)(body: (Scene, SceneRays) => Unit)(using VulkanDevice): Unit = withScope { scope =>
    val scene = scope(new Scene(glsl, environment, HdrPicture.formats(), new OneVersion(0), ArraySeq.empty, small, reflections = RayReflections))
    scene.views.prepare(ArraySeq.empty)
    body(scene, scope(new SceneRays(glsl, scene)))
  }

  private def stand(scene: Scene, mesh: Mesh, material: Material, at: Placement): SceneNode = scene.add(scene.load(Model(mesh, material)), at)

  /** once all that rays may meet is built */
  private def seen(scene: Scene, rays: SceneRays, view: SceneView)(using VulkanDevice): (light: HdrTestPixels, numbers: ViewTestPixels) = withPicture(viewpoint) { picture =>
    scene.prepare(picture.colorOverDepth.targets)
    picture.exposure = 0.01
    for (_ <- 0 until 8) device.queue.run("test/viewed") { list =>
      val seen = scene.select(list, viewpoint)
      rays.follow(list, seen)
      val draws = scene.prepass(list, seen, picture)
      scene.opaque(list, draws)
      scene.blended(list, draws)
      scene.views.draw(list, draws, view)
      picture.resolve(list)
    }.await()
    assert(rays.pending == 0)
    (light = HdrTestPixels.of(picture), numbers = ViewTestPixels.of(scene.views.numbers.nn))
  }

  private def countAt(scene: Scene, rays: SceneRays, x: Int = side / 2, y: Int = side / 2)(using VulkanDevice): Double = seen(scene, rays, SceneView.Rays).numbers(x, y, 0)

  deviceTest("each ray is counted with its turns, for what mirrors alone, and those of a pane are added to those of what is behind it") {
    withTraced() { (scene, rays) =>
      stand(scene, TestShapes.wall(4), RayMaterial(silver), ahead(6))
      stand(scene, TestShapes.wall(40), glowing("behind"), Placement.at(0, 0, -4, yaw = Math.PI))
      assert(countAt(scene, rays) == 1 && countAt(scene, rays, x = 2) == 0)
      rays.settings = RaySettings(perPixel = 4)
      assert(countAt(scene, rays) == 4)

      val plain = stand(scene, TestShapes.wall(4), Material("plain", roughness = 0.1), ahead(5))
      assert(countAt(scene, rays) == 0)
      scene.remove(plain)
      val pane = stand(scene, TestShapes.wall(4), RayMaterial(Material("pane", baseColor = LinearColor.white, transmission = 0.8, roughness = 0.05, doubleSided = true)), ahead(5))
      assert(countAt(scene, rays) == 4 + 4 * 2, "those of the mirror go through the pane, which is a turn")
      rays.settings = RaySettings(perPixel = 4, hasGlass = false)
      assert(countAt(scene, rays) == 4 + 4)
      scene.remove(pane)
      rays.settings = RaySettings(perPixel = 0)
      assert(countAt(scene, rays) == 0)
    }
    withTraced() { (scene, rays) =>
      stand(scene, TestShapes.wall(40), RayMaterial(silver), ahead(4))
      stand(scene, TestShapes.wall(40), RayMaterial(silver), Placement.at(0, 0, -4, yaw = Math.PI))
      for (turns <- 1 to 4) {
        rays.settings = RaySettings(turns = turns)
        assert(countAt(scene, rays) == turns)
      }
    }
  }

  deviceTest("the light of rays is all there is of a mirror in the dark, and none of what glows itself") {
    withTraced() { (scene, rays) =>
      stand(scene, TestShapes.wall(4), RayMaterial(Material("copper", baseColor = LinearColor(0.9, 0.5, 0.3), metallic = 1, roughness = 0.1)), ahead(6, x = -2))
      stand(scene, TestShapes.wall(4), glowing("lit"), ahead(6, x = 2.5))
      stand(scene, TestShapes.sphere(rings = 24), glowing("ball"), ahead(-3, x = -1))
      val (light, numbers) = seen(scene, rays, SceneView.RayLight)
      val mirrored = light.all.filter((x, _) => x > side / 2 + 2)
      assert(mirrored.count((x, y) => light.nits(x, y).r > 0.1 * glow) > 50)
      for ((x, y) <- mirrored) {
        val nits = light.nits(x, y)
        for ((expected, channel) <- ArraySeq(nits.r, nits.g, nits.b).zipWithIndex) assert(Math.abs(numbers(x, y, channel) / 0.01 - expected) <= 2e-3 * glow, s"$x, $y")
      }
      val glowing_ = light.all.filter((x, y) => x < side / 2 - 2 && light.nits(x, y).r > 0)
      assert(glowing_.size > 500 && glowing_.forall((x, y) => numbers(x, y, 0) == 0))
    }
  }

  deviceTest("a scene or a device without rays has a reason to refuse") {
    withScene(dark, new OneVersion(0)) { scene =>
      assert(scene.views.refusal(SceneView.Rays).nn.contains("send no rays") && scene.views.refusal(SceneView.RayLight) != null)
    }
    withScope { scope =>
      given lacking: VulkanDevice = scope(new VulkanDevice(device.physical.instance, VulkanNeeds(without = Set(VulkanFeature.RayQuery)), device.physical))
      withTraced() { (scene, _) =>
        assert(scene.views.refusal(SceneView.Rays).nn.contains(device.physical.toString) && scene.views.refusal(SceneView.Overdraw) == null)
      }(using lacking)
    }
  }
}
