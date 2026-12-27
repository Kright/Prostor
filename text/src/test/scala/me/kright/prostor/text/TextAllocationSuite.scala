package me.kright.prostor.text

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanGlslSuite}

import scala.util.Using

class TextAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  deviceTest("fifty lines on three displays, one of them another in each frame, allocate nothing") {
    Using.resource(new TextTestScreen(64, 64, displays = 3)) { screen =>
      val clock = new java.lang.StringBuilder
      requireQuiet { frame =>
        screen.text.clear()
        clock.setLength(0)
        clock.append(frame % 60).append(" / 60")
        for (i <- FastRange(50)) screen.text.line(if (i == 0) clock else "All lanterns are lit, Фонари горят", y = i / 50.0, size = 0.02, display = i % 3)
        device.queue.run("test/frame")(screen.record(_)).await()
      }
    }
  }
}
