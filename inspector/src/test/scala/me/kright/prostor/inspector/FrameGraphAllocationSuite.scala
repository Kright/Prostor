package me.kright.prostor.inspector

import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class FrameGraphAllocationSuite extends VulkanAllocationTests {
  deviceTest("a frame allocates nothing when the graph is there and was looked at a while ago") {
    withScope { scope =>
      val glsl = scope(new ShadercCompiler)
      val image = scope(new VulkanImage(VulkanImageInfo("test/image", VulkanFormat.Rgba8, 32, 32, target = true)))
      val pass = new VulkanRenderPass("test/pass", ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(0f, 0f, 0f, 1f))))
      val frames = scope(new VulkanFrames)
      val panel = scope(new FrameGraphPanel(glsl, frames.history))
      panel.pictures.ask()
      for (_ <- 0 until 3) frames.frame(list => list.render(pass)(_ => ()))
      Thread.sleep(1100)
      requireQuiet { _ =>
        frames.await()
        frames.frame(list => list.render(pass)(_ => ()))
      }
      assert(device.queue.observer == null)
    }
  }
}
