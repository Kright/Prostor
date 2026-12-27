package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.scene.TestScenes.{at, cockpit, models}
import me.kright.prostor.vulkan.VulkanAllocationTests

import scala.util.Random

class SceneCullerAllocationSuite extends SceneCullingSuite, VulkanAllocationTests {
  deviceTest("a frame of two selections, three displays and a mirror, in which a tree moves, allocates nothing once warm") {
    withCuller { (tables, culler) =>
      val random = new Random(1)
      val forest = models(random, tables).map(tables.objects.add(_, TestParts.placements(random, 100))).head
      val (viewpoint, other) = (cockpit(random, Pga3dPoint(0, 0, 0), displays = 3), cockpit(random, Pga3dPoint(0, 0, 0), displays = 1))
      val (views, mirror) = (CullView.ofDisplays(viewpoint), CullView.ofDisplays(other))
      requireQuiet { i =>
        tables.objects.moves.move(forest, i % 100, at(i, 0, i))
        device.queue.run("test/frame") { list =>
          val seen = culler.select(list, viewpoint)
          culler.cull(list, seen, views, samples = 4)
          culler.cull(list, seen, mirror, samples = 1)
          culler.cull(list, culler.select(list, other), mirror, samples = 4)
        }.await()
      }
    }
  }
}
