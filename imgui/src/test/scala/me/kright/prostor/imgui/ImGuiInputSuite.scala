package me.kright.prostor.imgui

import imgui.ImGui
import imgui.`type`.{ImFloat, ImString}
import imgui.flag.{ImGuiInputTextFlags, ImGuiMouseCursor}
import me.kright.prostor.glfw.GlfwTestInput.*
import me.kright.prostor.glfw.{Glfw, GlfwWindow}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanDevice, VulkanDeviceSuite}
import org.lwjgl.glfw.GLFW.*

/** By a GLFW without a desktop: it has windows, cursors and a clipboard of its own, and nobody sees them. */
class ImGuiInputSuite extends VulkanDeviceSuite {
  deviceTest("the mouse moves a slider, through the callbacks of the window, and the window hears it too") {
    withPanels { user =>
      val value = Array(0f)
      var (left, top) = (0f, 0f)
      val panel = () => {
        ImGui.sliderFloat("speed", value, 0f, 10f)
        left = ImGui.getItemRectMinX
        top = ImGui.getItemRectMinY
      }
      user.frames(3)(panel())
      assert(!user.panels.wantsMouse)
      enter(user.window, isInside = true)
      move(user.window, left + 5, top + 5)
      user.frames(2)(panel())
      assert(user.panels.wantsMouse && value(0) == 0f)
      button(user.window, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
      assert(user.window.mouse.buttons.isDown(GLFW_MOUSE_BUTTON_LEFT) && user.window.mouse.x == left + 5)
      user.frames(2)(panel())
      move(user.window, left + 90, top + 5)
      user.frames(2)(panel())
      assert(value(0) > 2f && value(0) < 8f)
      move(user.window, left + 900, top + 200)
      user.frames(2)(panel())
      assert(value(0) == 10f && user.panels.wantsMouse)
      button(user.window, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
      user.frames(2)(panel())
      assert(!user.panels.wantsMouse)
    }
  }

  deviceTest("letters go into the field that has been clicked, Russian ones too; Ctrl, Shift and the arrows select, the clipboard takes and gives") {
    withPanels { user =>
      val text = new ImString(100)
      val panel = () => { ImGui.setNextItemWidth(300f); ImGui.inputText("##name", text); () }
      user.click(30, 40)(panel())
      assert(user.panels.wantsKeys)
      for (codePoint <- "Прostor ё".codePoints.toArray) typed(user.window, codePoint)
      user.frames(3)(panel())
      assert(text.get == "Прostor ё" && user.window.typed.isEmpty)

      key(user.window, GLFW_KEY_LEFT_SHIFT, GLFW_PRESS)
      user.tap(GLFW_KEY_LEFT)(panel())
      user.tap(GLFW_KEY_LEFT)(panel())
      key(user.window, GLFW_KEY_LEFT_SHIFT, GLFW_RELEASE)
      key(user.window, GLFW_KEY_RIGHT_CONTROL, GLFW_PRESS)
      user.tap(GLFW_KEY_X)(panel())
      assert(text.get == "Прostor" && glfwGetClipboardString(user.window.handle) == " ё")
      glfwSetClipboardString(user.window.handle, "|вставка|")
      user.tap(GLFW_KEY_HOME)(panel())
      user.tap(GLFW_KEY_V)(panel())
      key(user.window, GLFW_KEY_RIGHT_CONTROL, GLFW_RELEASE)
      assert(text.get == "|вставка|Прostor")
    }
  }

  deviceTest("a number typed with a dot is read with it, whatever the language of the system") {
    withPanels { user =>
      val value = new ImFloat
      val panel = () => { ImGui.setNextItemWidth(300f); ImGui.inputFloat("##number", value, 0f, 0f, "%.2f", ImGuiInputTextFlags.AutoSelectAll); () }
      user.click(30, 40)(panel())
      for (codePoint <- "4.75".codePoints.toArray) typed(user.window, codePoint)
      user.frames(3)(panel())
      user.tap(GLFW_KEY_ENTER)(panel())
      assert(value.get == 4.75f)
    }
  }

  deviceTest("a captured mouse is not there for the panels, and is where it was when it is let go") {
    withPanels { user =>
      enter(user.window, isInside = true)
      move(user.window, 30, 40)
      user.frames(2)(())
      assert(user.panels.wantsMouse)
      user.window.mouse.isCaptured = true
      user.frames(2)(())
      assert(!user.panels.wantsMouse)
      move(user.window, 35, 45)
      user.frames(2)(())
      assert(!user.panels.wantsMouse)
      user.window.mouse.isCaptured = false
      move(user.window, 30, 40)
      user.frames(2)(())
      assert(user.panels.wantsMouse)
      enter(user.window, isInside = false)
      user.frames(2)(())
      assert(!user.panels.wantsMouse)
    }
  }

  deviceTest("the wheel scrolls the panel under the mouse") {
    withPanels { user =>
      var scrolled = 0f
      val panel = () => { for (i <- 0 until 100) ImGui.text(s"line $i"); scrolled = ImGui.getScrollY }
      user.frames(2)(panel())
      enter(user.window, isInside = true)
      move(user.window, 30, 40)
      user.frames(2)(panel())
      scroll(user.window, 0, -2)
      user.frames(3)(panel())
      assert(scrolled > 0f)
    }
  }

  deviceTest("a field asks for the cursor of text, and all else for the arrow") {
    withPanels { user =>
      val text = new ImString(100)
      val panel = () => { ImGui.setNextItemWidth(300f); ImGui.inputText("##name", text); () }
      user.frames(2)(panel())
      enter(user.window, isInside = true)
      move(user.window, 30, 40)
      user.frames(3)(panel())
      assert(ImGui.getMouseCursor == ImGuiMouseCursor.TextInput)
      move(user.window, 390, 290)
      user.frames(3)(panel())
      assert(ImGui.getMouseCursor == ImGuiMouseCursor.Arrow)
    }
  }

  deviceTest("closed, it hears nothing more, and the window hears as before") {
    withPanels { user =>
      user.frames(2)(())
      user.input.close()
      enter(user.window, isInside = true)
      move(user.window, 30, 40)
      key(user.window, GLFW_KEY_W, GLFW_PRESS)
      user.panels.frame(user.window.width, user.window.height, dt = 0.01)(())
      assert(!user.panels.wantsMouse && user.window.mouse.x == 30.0 && user.window.keys.wasPressed(GLFW_KEY_W))
    }
  }

  deviceTest("closed after its window it is refused by name, before it twice is once") {
    withPanels { user =>
      def inputOf(title: String): (GlfwWindow, ImGuiInput) = {
        val window = new GlfwWindow(user.glfw, title, 100, 100)
        (window, new ImGuiInput(user.panels, window))
      }

      val (late, ofLate) = inputOf("closed first")
      late.close()
      assert(intercept[IllegalStateException](ofLate.close()).getMessage == "the window \"closed first\" is closed")
      val (window, input) = inputOf("closed last")
      input.close()
      window.close()
      input.close()
    }
  }

  deviceTest("two windows with panels each: only those under the mouse want it") {
    withPanels { first =>
      withScope { scope =>
        val second = scope(new ImGuiTestUser(first.glfw))
        enter(second.window, isInside = true)
        move(second.window, 30, 40)
        for (_ <- 0 until 3) {
          first.frames(1)(())
          second.frames(1)(())
        }
        assert(!first.panels.wantsMouse && second.panels.wantsMouse)
      }
    }
  }

  private def withPanels(body: ImGuiTestUser => Unit)(using VulkanDevice): Unit = withScope { scope =>
    val glfw = scope(new Glfw(hasDesktop = false))
    body(scope(new ImGuiTestUser(glfw)))
  }
}
