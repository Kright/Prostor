package me.kright.prostor.loading

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.CellRange
import me.kright.prostor.scene.{OneVersion, Scene, SceneLimits, SceneSuite}
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.vulkan.VulkanAllocationTests
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.util.concurrent.ForkJoinPool

class CellWorldAllocationSuite extends SceneSuite, VulkanAllocationTests {
  deviceTest("a world of cells that stands, and a viewer who stands or goes a little to and fro, allocate nothing in a frame") {
    withScope { scope =>
      val limits = SceneLimits(geometryBytes = 64 << 20)
      val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0), room = limits))
      val streamer = scope(new WorldStreamer(scene, limits, cache = null, ForkJoinPool.commonPool))
      val trial = new CellTrial
      val world = new CellWorld(streamer, "quiet", CellRange(-40, -40, 39, 39, 500), CellForm.doubling(500, 8000), box = trial.box)(trial.things)
      val views = Array.tabulate(2)(i => looking(Pga3dPoint(3.0 * i, 10, 0), 64, 64))
      while (!world.isSettled) world.follow(views(0))
      // a plan of the streamer is begun in one frame of 64
      val bytes = leastBytes(enough = 60)(i => world.follow(views(i / 50)))
      info(s"$bytes bytes a frame")
      assert(bytes < 60)
    }
  }
}
