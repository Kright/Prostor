package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.view.{HdrPicture, TestCameras}
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.VulkanAllocationTests
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class MeshletsAllocationSuite extends SceneSuite, VulkanAllocationTests {
  for (skips <- ArraySeq(false, true)) {
    deviceTest(s"a frame of cut balls on three displays, in which one moves, allocates a few kilobytes for a display${if (skips) ", without what is covered too" else ""}") {
      assume(hasCount, "no pass of pieces is made")
      withScope { scope =>
        val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0), room = small, leastMeshlets = TestMeshlets.least, hasMeshlets = true))
        scene.skipsCovered = skips
        val random = new Random(1)
        val ball = scene.load(Model(TestMeshlets.cut(TestShapes.sphere(rings = 24), triangles = 12), Material("ball")))
        val moving = scene.add(ball, TestScenes.at(0, 0, 6))
        scene.add(ball, FlatArray.from(ArraySeq.fill(100)(TestScenes.at(random.between(-20.0, 20.0), 0, random.between(5.0, 60.0)))))
        val poses = ArraySeq.tabulate(100)(i => TestCameras.pose(random, 5))
        val viewpoint = TestCameras.cockpit(Pga3dMotor.id, width = 64, height = 40)
        withPicture(viewpoint) { picture =>
          requireAtMost(bytes = 2600 * viewpoint.groups.size) { i =>
            scene.move(moving, poses(i % poses.size))
            device.queue.run("test/frame")(draw(_, scene, viewpoint, picture)).await()
          }
        }
      }
    }
  }
}
