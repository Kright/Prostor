package me.kright.prostor.glfw

import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Using

/** windows that live in memory and need no display: without one only the last test is cancelled */
class GlfwWithoutDesktopSuite extends AnyFunSuite {
  test("a window without a desktop is shown, takes the focus, is resized, put away and full screen as any other") {
    Using.resource(new Glfw(hasDesktop = false)) { glfw =>
      Using.resource(new GlfwWindow(glfw, "a test of Prostor", 80, 60, isShown = false)) { window =>
        assert(window.isHidden && !window.isFocused && (window.width, window.height) == (80, 60) && window.scale == 1)
        window.show()
        glfw.poll()
        assert(!window.isHidden && window.isFocused && !window.isMinimized)

        glfwSetWindowSize(window.handle, 120, 50)
        glfw.poll()
        assert((window.width, window.height) == (120, 50))
        glfwIconifyWindow(window.handle)
        glfw.poll()
        assert(window.isMinimized)
        glfwRestoreWindow(window.handle)
        glfw.poll()
        assert(!window.isMinimized)

        val monitor = window.monitor
        assert(glfw.monitors.size == 1 && monitor.width > 120)
        window.fullScreen()
        glfw.poll()
        assert(window.isFullScreen && (window.width, window.height) == (monitor.width, monitor.height))
        window.leaveFullScreen()
        glfw.poll()
        assert(!window.isFullScreen && (window.width, window.height) == (120, 50))
        window.hide()
        assert(window.isHidden)
      }
    }
  }

  test("a key, a letter, a click and the clipboard of such a window") {
    Using.resource(new Glfw(hasDesktop = false)) { glfw =>
      Using.resource(new GlfwWindow(glfw, "a test of Prostor", 80, 60)) { window =>
        glfw.poll()
        GlfwTestInput.key(window, GLFW_KEY_W, GLFW_PRESS)
        GlfwTestInput.typed(window, 'w')
        GlfwTestInput.enter(window, isInside = true)
        GlfwTestInput.move(window, 30, 20)
        GlfwTestInput.button(window, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
        assert(window.keys.wasPressed(GLFW_KEY_W) && window.typed == "w" && window.mouse.isInside && window.mouse.x == 30 && window.mouse.buttons.isDown(GLFW_MOUSE_BUTTON_LEFT))
        window.mouse.isCaptured = true
        glfw.poll()
        assert(window.mouse.isCaptured && window.keys.isDown(GLFW_KEY_W) && !window.keys.wasPressed(GLFW_KEY_W))
        assert(new GlfwControllers(glfw).connected.isEmpty)
        glfwSetClipboardString(window.handle, "of a test")
        assert(glfwGetClipboardString(window.handle) == "of a test")
      }
    }
  }

  test("GLFW with a desktop starts after one without") {
    Using.resource(new Glfw(hasDesktop = false))(_ => assert(glfwGetPlatform() == GLFW_PLATFORM_NULL))
    val again = try new Glfw catch { case e: GlfwException => cancel(e) }
    Using.resource(again)(_ => assert(glfwGetPlatform() != GLFW_PLATFORM_NULL))
  }
}
