package me.kright.prostor.scene

import me.kright.prostor.scene.gpu.GrowingBuffer
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.ThreadAllocations

class GrowingBufferAllocationSuite extends VulkanDeviceSuite {
  deviceTest("a frame without a growth allocates nothing in it") {
    withScope { scope =>
      val buffer = scope(GrowingBuffer.of[Int]("test/ints", 8))
      device.queue.run("test/frame") { list =>
        val runs = Seq.fill(20)(ThreadAllocations.during {
          var i = 0
          while (i < 10_000) {
            buffer.complete(list)
            i += 1
          }
        })
        assert(runs.last == 0, s"$runs")
      }
    }
  }
}
