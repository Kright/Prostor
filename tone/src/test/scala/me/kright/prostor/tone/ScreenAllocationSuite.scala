package me.kright.prostor.tone

import me.kright.prostor.view.HdrPicture
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class ScreenAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  deviceTest("a frame for screens that take turns, corrected and of HDR, with their chart, allocates nothing once warm") {
    withScope { scope =>
      val picture = scope(new HdrPicture("test", width = 16, height = 16))
      val tone = scope(new PlainTone(glsl))
      val chart = scope(new ScreenChart(glsl))
      val shown = scope(new VulkanImage(VulkanImageInfo("test/window", VulkanFormat.Rgb10A2, 16, 16, target = true)))
      val screens = ArraySeq(Screen.neutral, Screen(white = 150, black = 0.1, gamma = 1.1, red = 0.9), Screen(VulkanSignal.Hdr10, peak = 1000))
      requireQuiet { frame =>
        val screen = screens(frame % screens.length)
        val ticket = device.queue.run("test/frame") { list =>
          list.render(picture.cleared)(_ => ())
          picture.resolve(list)
          tone.draw(list, picture, shown, screen)
          chart.draw(list, shown, screen)
        }
        ticket.await()
      }
    }
  }
}
