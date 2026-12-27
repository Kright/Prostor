package me.kright.prostor.glfw

import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

class GlfwReadmeSuite extends AnyFunSuite {
  test("the example of the README") {
    withScope { scope =>
      val glfw = scope(try new Glfw catch { case e: GlfwException => cancel(e) })
      GlfwTestWindow.hint(isVisible = false)
      val window = scope(new GlfwWindow(glfw, "Fly", 1280, 720))
      val instance = scope(new VulkanInstance("fly", VulkanValidation.Off, glfw.surfaceExtensions))
      if (instance.devices.isEmpty) cancel("no device of Vulkan on this machine")
      given device: VulkanDevice = scope(new VulkanDevice(instance, VulkanNeeds(Set(VulkanFeature.Swapchain))))
      val surface = scope(new VulkanWindowSurface("main", window))
      val frames = scope(new VulkanFrames)
      val controllers = new GlfwControllers(glfw)
      val camera = scope(new GlfwTestCamera(frames = 5, window.handle))

      while (!glfwWindowShouldClose(window.handle)) {
        frames.await()
        surface.acquire()
        glfw.poll()
        controllers.read()

        if (window.keys.wasPressed(GLFW_KEY_F11)) { if (window.isFullScreen) window.leaveFullScreen() else window.fullScreen() }
        window.mouse.isCaptured = window.mouse.buttons.isDown(GLFW_MOUSE_BUTTON_RIGHT)
        if (window.mouse.isCaptured) camera.turn(window.mouse.dx, window.mouse.dy)
        if (window.keys.isDown(GLFW_KEY_W)) camera.go()
        for (controller <- controllers.connected) camera.steer(controller.axes(0))

        frames.frame { list =>
          camera.draw(list)
          list.show(camera.picture, surface)
        }
      }
      assert(surface.swapchain.nn.width == window.width && camera.framesLeft == 0)
    }
  }
}
