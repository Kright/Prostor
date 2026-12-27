package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.view.{TestCameras, Viewpoint}
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.Material
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanDevice}

import scala.collection.immutable.ArraySeq

class LiveMeshAllocationSuite extends SceneSuite, VulkanAllocationTests {
  deviceTest("a frame in which five flags wave, two of them with colours, allocates nothing once warm") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val flags = ArraySeq.tabulate(5)(i => scene.live(if (i < 2) MeshShapes.manyColored(TestFlag.mesh) else TestFlag.mesh, Material("cloth"), at(i, 0, 5).pose))
      val viewpoint = TestCameras.cockpit(Pga3dMotor.id, width = 64, height = 40)
      requireQuiet(frame(scene, flags, viewpoint, _))
      flags.foreach(_.close())
    }
  }

  private def frame(scene: Scene, flags: ArraySeq[LiveMesh], viewpoint: Viewpoint, i: Int)(using VulkanDevice): Unit = {
    var k = 0
    while (k < flags.length) {
      TestFlag.wave(flags(k), height = 0.2, phase = 0.1 * i + k)
      scene.update(flags(k))
      k += 1
    }
    device.queue.run("test/frame")(scene.select(_, viewpoint)).await()
  }
}
