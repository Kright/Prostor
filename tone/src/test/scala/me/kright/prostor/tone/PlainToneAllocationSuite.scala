package me.kright.prostor.tone

import me.kright.prostor.view.HdrPicture
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

class PlainToneAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  deviceTest("a frame that clears a picture, resolves it and shows it in two images allocates nothing once warm") {
    withScope { scope =>
      val picture = scope(new HdrPicture("test", width = 16, height = 16))
      val tone = scope(new PlainTone(glsl))
      def shown(label: String): VulkanImage = scope(new VulkanImage(VulkanImageInfo(label, VulkanFormat.Rgba8, 16, 16, target = true)))

      val window = shown("test/window")
      val tool = shown("test/tool")
      requireQuiet { _ =>
        val ticket = device.queue.run("test/frame") { list =>
          list.render(picture.cleared)(_ => ())
          picture.resolve(list)
          tone.draw(list, picture, window)
          tone.draw(list, picture, tool)
        }
        ticket.await()
      }
    }
  }
}
