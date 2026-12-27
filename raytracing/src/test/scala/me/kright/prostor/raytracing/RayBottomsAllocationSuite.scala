package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.model.{Material, Model}
import me.kright.prostor.scene.*
import me.kright.prostor.scene.gpu.SceneBuffers
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanRays, VulkanStructureBuilder}

import scala.collection.immutable.ArraySeq
import scala.util.Random

class RayBottomsAllocationSuite extends SceneSuite, VulkanRays, VulkanAllocationTests {
  deviceTest("a frame in which nothing new is asked for, and one in which what is there is asked for again, allocate nothing once warm") {
    withScope { scope =>
      val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0), ArraySeq.empty, small))
      val bottoms = scope(new RayBottoms(scene.tables.geometry, scope(new VulkanStructureBuilder("rays/builder"))))
      val node = scene.add(scene.load(Model(TestParts.mesh(new Random(1), "soup"), Material("plain"))), TestScenes.at(0, 0, 0))
      val version = node.parts(0).mesh.firstVersion
      val seen = {
        var buffers: SceneBuffers | Null = null
        device.queue.run("test/select")(list => buffers = scene.select(list, looking(Pga3dPoint(0, 0, -5), 64, 40)).buffers).await()
        buffers.nn
      }

      requireQuiet { _ =>
        device.queue.run("test/frame") { list =>
          bottoms.ask(version)
          bottoms.build(list, seen, budget = 130_000)
        }.await()
      }
      assert(bottoms.count == 1 && bottoms.pending == 0)
    }
  }
}
