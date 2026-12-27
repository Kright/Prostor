package me.kright.prostor.raytracing

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.model.{Material, Model}
import me.kright.prostor.scene.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.VulkanAllocationTests
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.ThreadAllocations

import scala.collection.immutable.ArraySeq
import scala.util.Random

class SceneRaysAllocationSuite extends FollowedSceneSuite, VulkanAllocationTests {
  private val framesInBatch = 500

  deviceTest("a frame with rays allocates nothing once warm, whoever moves") {
    withFollowed(new OneVersion(0)) { followed =>
      val random = new Random(1)
      for (model <- TestScenes.models(random, followed.scene.tables)) followed.scene.add(model, FlatArray.from(Seq.fill(20)(TestParts.placement(random))))
      val viewpoints = Seq.tabulate(8)(i => looking(Pga3dPoint(i, 0, -5), width = 64, height = 40)).toArray
      followed.settle(viewpoints(0))
      requireQuiet(i => followed.frame(viewpoints(i % viewpoints.length)))
    }
  }

  deviceTest("rays in what a frame draws allocate nothing once warm") {
    withScope { scope =>
      val viewpoint = looking(Pga3dPoint(0, 0, 0), width = 16, height = 16)
      withPicture(viewpoint) { picture =>
        val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0), ArraySeq.empty, small, reflections = RayReflections))
        val rays = scope(new SceneRays(glsl, scene))
        scene.add(scene.load(Model(TestShapes.wall(3), RayMaterial(Material("paint", roughness = 0.1)))), at(0, 0, 5))
        scene.add(scene.load(Model(TestShapes.wall(1), RayMaterial(Material("pane", transmission = 0.8, roughness = 0.1)))), at(0, 0, 4))
        scene.prepare(picture.colorOverDepth.targets)
        def bytesOfFrame(count: Int): Long = {
          rays.settings = RaySettings(perPixel = count)
          val ofBatches = for (_ <- 0 until 15) yield ThreadAllocations.during {
            for (_ <- 0 until framesInBatch) device.queue.run("test/frame") { list =>
              val seen = scene.select(list, viewpoint)
              rays.follow(list, seen)
              val draws = scene.prepass(list, seen, picture)
              scene.opaque(list, draws)
              scene.blended(list, draws)
            }.await()
          } / framesInBatch
          ofBatches.min
        }
        // `prepass` allocates the planes of the displays
        val (plain, traced) = (bytesOfFrame(0), bytesOfFrame(1))
        assert(traced <= plain, "bytes")
        assert(rays.things == 2 && rays.pending == 0)
      }
    }
  }
}
