package me.kright.prostor.imgui

import imgui.ImGui
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

/** pictures to look at, in `target/pictures` */
class ImGuiPicturesSuite extends VulkanDeviceSuite {
  for (scale <- Seq(1.0, 1.5)) deviceTest(s"the demo window of ImGui, text in Russian and a picture in a panel, at scale $scale") {
    withScope { scope =>
      val screen = scope(new ImGuiTestScreen((1000 * scale).toInt, (420 * scale).toInt, scale))
      val seen = scope(ImGuiTestPicture.gradient(VulkanFormat.Rgba8))
      val speed = Array(3f)
      val pixels = screen.settle() {
        ImGui.showDemoWindow()
        ImGui.setWindowPos("Dear ImGui Demo", (10 * scale).toFloat, (10 * scale).toFloat)
        ImGui.setWindowSize("Dear ImGui Demo", (400 * scale).toFloat, (400 * scale).toFloat)
        ImGui.setNextWindowPos((420 * scale).toFloat, (10 * scale).toFloat)
        ImGui.begin("Машина")
        ImGui.sliderFloat("скорость, м/с", speed, 0f, 10f)
        ImGui.textUnformatted("Съешь ещё этих мягких французских булок, да выпей чаю")
        ImGui.textUnformatted("Ελληνικά, 100%, 5 м², «ёлочки» — тире… №")
        ImGui.image(ImGuiTexture.of(seen.whole), (256 * scale).toFloat, (128 * scale).toFloat)
        ImGui.end()
      }.draw().save(s"demo-$scale")
      assert(pixels.all.exists((x, y) => pixels.rgba(x, y) != ImGuiTestScreen.background))
    }
  }
}
