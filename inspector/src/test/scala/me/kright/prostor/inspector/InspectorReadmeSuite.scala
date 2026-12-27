package me.kright.prostor.inspector

import imgui.ImGui
import me.kright.prostor.imgui.ImGuiTestScreen
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

class InspectorReadmeSuite extends VulkanDeviceSuite {
  deviceTest("the example of the README") {
    withScope { scope =>
      val screen = scope(new ImGuiTestScreen(420, 300))
      val (width, height, dt) = (screen.width, screen.height, 1.0 / 60)
      import screen.{cleared, glsl, over, panels}
      val color = scope(new VulkanImage(VulkanImageInfo("world/color", VulkanFormat.Rgba16Float, 64, 64, samples = 4, target = true)))
      val world = new VulkanRenderPass("world", ArraySeq(VulkanAttachment(color.whole, VulkanLoad.Clear(0f, 1f, 0f, 1f))))
      val frames = scope(new VulkanFrames)
      val times = new FrameTimes(frames.history)
      val memory = new DeviceMemory
      val image = scope(new FrameImage(glsl))
      image.choose("world/color")
      val graph = scope(new FrameGraphPanel(glsl, frames.history))

      for (_ <- 0 until 5) {
        frames.await()
        panels.frame(width, height, dt) {
          if (ImGui.begin("Times")) times.draw()
          ImGui.end()
          if (ImGui.begin("Memory")) memory.draw()
          ImGui.end()
          if (ImGui.begin("Image")) image.draw()
          ImGui.end()
          if (ImGui.begin("Graph")) graph.draw()
          ImGui.end()
        }
        frames.frame { list =>
          list.render(world)(_ => ())
          image.record(list)
          list.render(cleared)(_ => ())
          list.render(over)(render => panels.draw(list, render))
        }
      }
      assert(graph.graph.passes.map(_.path).containsSlice(Seq("world", "cleared", "panels")))
      assert(times.rows.map(_.label).containsSlice(Seq("world", "inspector/resolved", "inspector/image", "cleared", "panels")))
    }
  }
}
