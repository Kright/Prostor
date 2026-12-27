package me.kright.prostor.glfw

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import org.lwjgl.glfw.GLFW.{GLFW_PLATFORM_WAYLAND, GLFW_PLATFORM_WIN32, glfwGetPlatform}

class GlfwSurfaceSuite extends VulkanWindowTests with GlfwTestWindows {
  deviceTest("a window resized before its events are read gets another swapchain when the driver tells of it, and no frame is lost") {
    glfw.poll()
    assume(glfwGetPlatform() != GLFW_PLATFORM_WAYLAND, "Wayland resizes with the present")
    assume(glfwGetPlatform() != GLFW_PLATFORM_WIN32, "Windows tells a window its size at once")
    withScope { scope =>
      val picture = pictureOf(scope)
      val window = scope(new GlfwTestWindow(glfw, 16, 8, isVisible = true))
      val surface = scope(new VulkanWindowSurface("window", window))
      def frame(): Unit = {
        assert(surface.acquire(vsync = false, timeoutNs = 5_000_000_000L))
        device.queue.run("test/frame")(_.show(picture.whole, surface))
      }

      frame()
      for ((width, height) <- Seq((24, 12), (32, 16), (16, 8), (24, 12))) {
        window.resizeUnheard(width, height)
        // Mesa tells it some frames later, by a present or by the next image
        var frames = 0
        while (surface.swapchain.nn.width != width && frames < 100) {
          frame()
          frames += 1
        }
        assert(surface.swapchain.nn.width == width && window.width == 16)
        if (device.physical.driver.startsWith("NVIDIA")) assert(frames == 2)
      }
    }
  }

  deviceTest("an image the display has not let go is not given, and is a moment later") {
    withScope { scope =>
      val picture = pictureOf(scope)
      val surface = scope(new VulkanWindowSurface("window", scope(open(16, 8))))
      var frames = 0
      while (surface.acquire(timeoutNs = 0L)) {
        if (frames == 4) cancel("the display lets every image go at once: it sleeps, or the window is not on it")
        device.queue.run("test/frame")(_.show(picture.whole, surface))
        frames += 1
      }
      assert(surface.image == null && surface.swapchain.nn.state == VulkanSwapchainState.Good)
      assert(surface.acquire() && surface.image != null)
    }
  }

  deviceTest("a window destroyed under its surface and made again gets a new surface") {
    glfw.poll()
    assume(glfwGetPlatform() != GLFW_PLATFORM_WAYLAND, "Wayland ends the connection of a program that does it")
    assume(!device.physical.driver.startsWith("NVIDIA"), "NVIDIA loses the device by it")
    withScope { scope =>
      val picture = pictureOf(scope)
      val window = scope(new GlfwTestWindow(glfw, 16, 8, isVisible = true))
      val surface = scope(new VulkanWindowSurface("window", window))
      def frame(): Boolean = {
        glfw.poll()
        val got = surface.acquire(vsync = false)
        device.queue.run("test/frame")(_.show(picture.whole, surface))
        got
      }

      assert(frame() && frame())
      window.replace()
      val shown = Seq.fill(10)(frame())
      assert(window.surfacesMade == 2 && shown.takeRight(5).forall(identity))
    }
  }

  deviceTest("a window closed before its surface is refused by name, and shows on") {
    withScope { scope =>
      val picture = pictureOf(scope)
      GlfwTestWindow.hint(isVisible = true)
      val window = scope(new GlfwWindow(glfw, "a test of Prostor", 16, 8))
      val surface = scope(new VulkanWindowSurface("main", window))
      def frame(): Unit = {
        glfw.poll()
        assert(surface.acquire(vsync = false))
        device.queue.run("test/frame")(_.show(picture.whole, surface))
      }

      frame()
      val refused = intercept[IllegalStateException](window.close())
      assert(refused.getMessage == "the window \"a test of Prostor\" is closed before its surface main, which goes first")
      frame()
      surface.close()
      window.close()
      window.close()
    }
  }

  private def pictureOf(scope: CloseableScope)(using VulkanDevice): VulkanImage = {
    val picture = scope(new VulkanImage(VulkanImageInfo("test/picture", VulkanFormat.Rgba8, 16, 8)))
    VulkanTestPictures.upload(picture.whole, VulkanTestPictures.noise(picture.whole, seed = 1))
    picture
  }
}
