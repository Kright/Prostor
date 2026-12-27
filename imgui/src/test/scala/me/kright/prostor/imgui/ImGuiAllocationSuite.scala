package me.kright.prostor.imgui

import imgui.ImGui
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanFormat, VulkanFrames}
import me.kright.prostor.vulkan.VulkanTestData.withScope

class ImGuiAllocationSuite extends VulkanAllocationTests {
  deviceTest("a warm frame of panels allocates nothing") {
    withScope { scope =>
      val screen = scope(new ImGuiTestScreen(400, 300))
      val picture = scope(ImGuiTestPicture.gradient(VulkanFormat.Rgba8))
      val frames = scope(new VulkanFrames)
      val speed = Array(3f)
      requireQuiet { _ =>
        frames.await()
        screen.frame {
          ImGui.begin("panel")
          ImGui.sliderFloat("speed", speed, 0f, 10f)
          ImGui.image(ImGuiTexture.of(picture.whole), 100f, 50f)
          ImGui.end()
          ImGui.begin("another")
          ImGui.textUnformatted("text")
          ImGui.end()
        }
        frames.frame(screen.record(_))
      }
    }
  }
}
