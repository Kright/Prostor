package me.kright.prostor.imgui

import imgui.ImGui
import me.kright.prostor.glfw.*
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class ImGuiReadmeSuite extends AnyFunSuite {
  test("the example of the README") {
    withScope { scope =>
      val glfw = scope(try new Glfw catch { case e: GlfwException => cancel(e) })
      GlfwTestWindow.hint(isVisible = false)
      val window = scope(new GlfwWindow(glfw, "Panels", 640, 360))
      val instance = scope(new VulkanInstance("panels", VulkanValidation.Off, glfw.surfaceExtensions))
      if (instance.devices.isEmpty) cancel("no device of Vulkan on this machine")
      given device: VulkanDevice = scope(new VulkanDevice(instance, VulkanNeeds(Set(VulkanFeature.Swapchain))))
      val surface = scope(new VulkanWindowSurface("main", window))
      val frames = scope(new VulkanFrames)
      val glsl = scope(new ShadercCompiler)
      val camera = scope(new GlfwTestCamera(frames = 5, window.handle))
      val shown = scope(new VulkanImage(VulkanImageInfo("shown", VulkanFormat.Rgba8, window.width, window.height, target = true)))

      val over = new VulkanRenderPass("panels", ArraySeq(VulkanAttachment(shown.whole, VulkanLoad.Keep)))
      val panels = scope(new ImGuiPanels("panels", glsl, over.targets, scale = window.scale))
      val input = scope(new ImGuiInput(panels, window))
      val speed = Array(3f)

      while (!glfwWindowShouldClose(window.handle)) {
        frames.await()
        surface.acquire()
        glfw.poll()
        input.frame(dt = 1.0 / 60) {
          ImGui.begin("Машина")
          ImGui.sliderFloat("скорость", speed, 0f, 10f)
          ImGui.image(ImGuiTexture.of(camera.picture), 320f, 180f)
          ImGui.end()
        }
        if (!panels.wantsKeys && window.keys.isDown(GLFW_KEY_W)) camera.go()

        frames.frame { list =>
          camera.draw(list)
          list.blit(camera.picture, shown.whole)
          list.render(over) { render => panels.draw(list, render) }
          list.show(shown.whole, surface)
        }
      }
      assert(camera.framesLeft == 0 && speed(0) == 3f)
    }
  }
}
