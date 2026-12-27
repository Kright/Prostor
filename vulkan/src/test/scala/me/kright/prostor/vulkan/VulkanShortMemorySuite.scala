package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** a device that takes 64 MB */
class VulkanShortMemorySuite extends VulkanDeviceSuite {
  override protected def needs: VulkanNeeds = VulkanNeeds(stagingBytes = 1 << 20, heapBytes = 64L << 20)

  private def target(label: String, side: Int)(using VulkanDevice): VulkanImage =
    new VulkanImage(VulkanImageInfo(label, VulkanFormat.Rgba16Float, side, side, target = true))

  private def freeAll()(using device: VulkanDevice): Unit = while (device.lifetimes.waitingCount > 0) device.queue.flush().await()

  deviceTest("a picture there is no memory for is refused by name and leaves nothing behind; what is there stays, and what is freed is taken again") {
    withScope { scope =>
      val first = target("test/first", side = 2048)
      val alive = device.lifetimes.live
      for (label <- Seq("test/second", "test/third")) {
        val refused = intercept[VulkanException](target(label, side = 2560))
        assert(refused.getMessage == s"$label: 2560x2560 Rgba16Float was not made, vmaCreateImage: VK_ERROR_OUT_OF_DEVICE_MEMORY")
      }
      assert(device.lifetimes.live.corresponds(alive)(_ eq _))
      val pass = new VulkanRenderPass("first", ArraySeq(VulkanAttachment(first.whole, VulkanLoad.Discard)))
      device.queue.run("test/first")(_.render(pass)(_ => ()))
      first.close()
      device.queue.flush().await()
      scope(target("test/second", side = 2560))
    }
  }

  deviceTest("what finds no room on a card with memory of its own is counted until it is freed; what asked for the memory of the computer is not") {
    freeAll()
    withScope { scope =>
      def buffer(memory: VulkanMemory): VulkanBuffer[Int] = new VulkanBuffer[Int]("test/buffer", 1 << 20, memory)
      def image(): VulkanImage = new VulkanImage(VulkanImageInfo("test/image", VulkanFormat.Rgba8, 1024, 1024))
      scope(buffer(VulkanMemory.CpuWrite))
      scope(buffer(VulkanMemory.CpuRead))
      scope(buffer(VulkanMemory.Gpu))
      scope(image())
      assert(device.allocator.strayedBytes == 0)

      if (device.physical.discrete) {
        val filling = ArrayBuffer[VulkanBuffer[Int]]()
        while (device.allocator.strayedBytes == 0) filling += buffer(VulkanMemory.Gpu)
        assert(filling.length > 8 && device.allocator.strayedBytes == filling.last.allocatedBytes)
        val late = image()
        assert(device.allocator.strayedBytes == filling.last.allocatedBytes + late.allocatedBytes)
        late.close()
        filling.foreach(_.close())
        freeAll()
        assert(device.allocator.strayedBytes == 0)
      }
    }
  }
}
