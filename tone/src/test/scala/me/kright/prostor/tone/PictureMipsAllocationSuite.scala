package me.kright.prostor.tone

import me.kright.prostor.view.HdrPicture
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanGlslSuite}

class PictureMipsAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  deviceTest("a frame that fills the mips of two pictures allocates nothing once warm") {
    withScope { scope =>
      val mips = scope(new PictureMips(glsl))
      val (mirror, screen) = (scope(new HdrPicture("test/mirror", 20, 9, mips = true)), scope(new HdrPicture("test/screen", 16, 16, mips = true)))
      requireQuiet { _ =>
        device.queue.run("test/frame") { list =>
          list.render(mirror.cleared)(_ => ())
          list.render(screen.cleared)(_ => ())
          mirror.resolve(list)
          screen.resolve(list)
          mips.fill(list, mirror.resolved)
          mips.fill(list, screen.resolved)
        }.await()
      }
    }
  }
}
