package me.kright.prostor.scene

import me.kright.prostor.scene.gpu.ScratchBuffer
import me.kright.prostor.vulkan.*

import scala.util.Using

class ScratchBufferSuite extends VulkanDeviceSuite {
  deviceTest("`fit` takes what is needed and no more, whatever was needed before; `reserve` doubles; neither gets shorter") {
    Using.resource(new ScratchBuffer[Int]("test/scratch")) { scratch =>
      assert(scratch.fit(200).count == 200 && scratch.fit(300).count == 300 && scratch.fit(200).count == 300)
      assert(scratch.reserve(301).count == 600 && (scratch.fit(600) eq scratch.buffer))
    }
    assert(device.lifetimes.live.isEmpty)
  }
}
