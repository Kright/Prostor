package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.glfw.GlfwTestInput
import me.kright.prostor.model.{LinearColor, Material, Model, SolidMesh}
import me.kright.prostor.monitors.WindowSpread
import me.kright.prostor.view.Displays
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}
import org.lwjgl.glfw.GLFW.*

import java.nio.file.Path
import javax.imageio.ImageIO
import scala.util.Using

/** whole programs with windows that nobody sees; they need no display, so without one they are not cancelled */
class AppWithoutDesktopSuite extends ProstorAppTests {
  private def withApp(card: VulkanPhysicalDevice)(body: ProstorApp => Unit): Unit =
    Using.resource(new ProstorApp("test", 320, 200, inspector = true, hasDesktop = false, validation = VulkanValidation.Core, card = sameAs(card), cache = null, tell = _ => ()))(body)

  private def turn(app: ProstorApp, count: Int = 1)(panels: => Unit = ()): Unit = for (_ <- 0 until count) {
    assert(app.nextFrame())
    panels
    app.draw(app.look(Pga3dMotor.id, Displays.row(app.windows.size, width = 1, height = 1, distance = 1)))
  }

  cardTest("a menu is clicked, a key is pressed, a model is loaded and the picture saved, as in a window that is seen") { card =>
    withApp(card) { app =>
      val window = app.window.nn
      val box = app.build("box")(Model(SolidMesh.box("box", Pga3dAABB(Pga3dPoint(-1, -1, 5), Pga3dPoint(1, 1, 7))), Material("paint", baseColor = LinearColor(0.8, 0.1, 0.1))))
      while (!box.isLoaded || !app.isWorldReady) turn(app)()
      assert(app.windows(0).surface == null && app.settings.vsync && app.input.isFocused && !window.isHidden)

      var clicks = 0
      def menu(): Unit = {
        ImGui.setNextWindowPos(0f, 0f)
        ImGui.setNextWindowSize(100f, 80f)
        ImGui.begin("menu")
        ImGui.setCursorPos(0f, 20f)
        if (ImGui.button("start", 100f, 50f)) clicks += 1
        ImGui.end()
      }

      GlfwTestInput.enter(window, isInside = true)
      GlfwTestInput.move(window, 50, 40)
      turn(app, 3)(menu())
      GlfwTestInput.button(window, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS)
      turn(app, 2)(menu())
      assert(!app.input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT))
      GlfwTestInput.button(window, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE)
      turn(app, 2)(menu())
      assert(clicks == 1)
      GlfwTestInput.move(window, 200, 150)
      GlfwTestInput.key(window, GLFW_KEY_W, GLFW_PRESS)
      turn(app)(menu())
      assert(app.input.isDown(GLFW_KEY_W) && app.input.x == 200)

      val file = Path.of("target", "pictures", "without a desktop.png")
      app.savePng(file)
      val saved = ImageIO.read(file.toFile).nn
      val middle = saved.getRGB(160, 100)
      assert(saved.getWidth == 320 && (middle >> 16 & 255) > 2 * (middle & 255))
    }
  }

  cardTest("it is resized, goes over its monitor by F11 and back, is put away without a picture, and its cross ends the loop") { card =>
    withApp(card) { app =>
      val window = app.window.nn
      turn(app)()
      glfwSetWindowSize(window.handle, 200, 120)
      turn(app, 2)()
      assert(app.width == 200 && app.height == 120)

      def press(key: Int): Unit = {
        GlfwTestInput.key(window, key, GLFW_PRESS)
        turn(app)()
        GlfwTestInput.key(window, key, GLFW_RELEASE)
        turn(app, 2)()
      }

      val monitor = window.monitor
      press(GLFW_KEY_F11)
      assert(app.monitors.spread == WindowSpread.Monitor && app.width == monitor.width && app.height == monitor.height && app.monitors.refusal != null)
      press(GLFW_KEY_F11)
      assert(app.monitors.spread == WindowSpread.Window && app.width == 200)

      while (!app.isWorldReady) turn(app)()
      glfwIconifyWindow(window.handle)
      turn(app)()
      assert(app.nextFrame())
      app.draw(app.look(Pga3dMotor.id))(_ => fail("it is put away"))
      glfwRestoreWindow(window.handle)
      turn(app, 2)()
      app.addWindow(80, 60)
      turn(app, 2)()
      assert(app.width == 280 && !app.windows(1).window.nn.isHidden)
      glfwSetWindowShouldClose(window.handle, true)
      assert(!app.nextFrame())
    }
  }
}
