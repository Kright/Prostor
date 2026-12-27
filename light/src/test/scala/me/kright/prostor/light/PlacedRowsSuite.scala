package me.kright.prostor.light

import me.kright.prostor.light.shadow.PlacedRows
import me.kright.prostor.vulkan.VulkanGlslSuite

import scala.util.Using

class PlacedRowsSuite extends VulkanGlslSuite {
  deviceTest("a second viewpoint of a list has rows of its own, lists after each other share them") {
    Using.resource(new PlacedRows) { rows =>
      device.queue.run("test/two viewpoints") { list =>
        rows.reserve(list, count = 3)
        val ofFirst = rows.shown.buffer
        rows.reserve(list, count = 3)
        assert(rows.shown.buffer ne ofFirst)
      }.await()
      val last = rows.shown
      for (_ <- 0 until 10) {
        device.queue.run("test/frame")(list => rows.reserve(list, count = 3)).await()
        assert(rows.shown eq last)
      }
    }
  }
}
