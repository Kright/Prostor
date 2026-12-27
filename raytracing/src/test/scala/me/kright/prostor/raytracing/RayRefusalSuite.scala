package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.{Material, Model}
import me.kright.prostor.scene.{OneVersion, SceneSuite, TestScenes, TestShapes}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanFeature, VulkanNeeds}

class RayRefusalSuite extends SceneSuite {
  override protected def needs: VulkanNeeds = VulkanNeeds(without = Set(VulkanFeature.RayQuery))

  deviceTest("a device without ray queries is told by name, makes nothing for rays and records nothing") {
    withScene(daylight, new OneVersion(0)) { scene =>
      scene.add(scene.load(Model(TestShapes.wall(1), Material("plain"))), TestScenes.at(0, 0, 0))
      val viewpoint = looking(Pga3dPoint(0, 0, -5), width = 64, height = 40)
      device.queue.run("test/warm")(scene.select(_, viewpoint)).await()
      val before = device.lifetimes.live.size
      withScope { scope =>
        val rays = scope(new SceneRays(glsl, scene))
        assert(rays.refusal.nn == s"${device.physical}: no `rayQuery with accelerationStructure`")
        device.queue.run("test/frame") { list =>
          val seen = scene.select(list, viewpoint)
          val rows = list.record.rowCount
          assert(rays.follow(list, seen).bits == 0 && list.record.rowCount == rows)
        }.await()
        assert(rays.things == 0 && rays.pending == 0 && rays.bytes == 0 && device.lifetimes.live.size == before)
      }
    }
  }
}
