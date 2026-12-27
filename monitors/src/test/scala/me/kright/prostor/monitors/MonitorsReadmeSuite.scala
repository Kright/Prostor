package me.kright.prostor.monitors

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.glfw.*
import me.kright.prostor.imgui.{ImGuiInput, ImGuiTestScreen}
import me.kright.prostor.view.{Camera, DisplayArea}
import me.kright.prostor.vulkan.VulkanDeviceSuite
import org.lwjgl.glfw.GLFW.*

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

class MonitorsReadmeSuite extends VulkanDeviceSuite {
  /** in place of a renderer: what it is asked for, till the window is closed */
  private final class Renderer(window: GlfwWindow) {
    val drawn: mutable.ArrayBuffer[DisplayArea] = mutable.ArrayBuffer.empty
    val menus: mutable.ArrayBuffer[DisplayArea] = mutable.ArrayBuffer.empty

    def draw(camera: Camera, area: DisplayArea): Unit = drawn += area

    def drawMenu(area: DisplayArea): Unit = {
      menus += area
      if (menus.size == 3) glfwSetWindowShouldClose(window.handle, true)
    }
  }

  deviceTest("the example of the README") {
    val glfw = try new Glfw catch { case e: GlfwException => cancel(e) }
    Using.Manager { use =>
      use(glfw)
      GlfwTestWindow.hint(isVisible = false)
      val window = use(new GlfwWindow(glfw, "Monitors", 640, 360))
      val screen = use(new ImGuiTestScreen(640, 360))
      val input = use(new ImGuiInput(screen.panels, window))
      val yours = new Renderer(window)
      val pose = Pga3dMotor.id
      val file = Path.of("target", "monitors-readme.txt")
      Files.createDirectories(file.getParent)
      Files.writeString(file, "count = Three\nwidth = 0.55")

      val on = new DeskWindow(window)
      val panel = new RigPanel(on)
      var told = Option.when(Files.exists(file))(MonitorRig.parse(Files.readString(file)))

      while (!glfwWindowShouldClose(window.handle)) {
        glfw.poll()
        if (window.keys.wasPressed(GLFW_KEY_F11)) on.spread = on.next()
        val rig = told.getOrElse(on.desk.guess)
        input.frame(dt = 1.0 / 60) {
          if (ImGui.begin("Monitors")) {
            val changed = panel.draw(rig, ArraySeq(on.area), fovY = 0.9)
            if (changed != rig) told = Some(changed)
          }
          ImGui.end()
        }

        val displays = on.displaysAt(fovY = 0.9, rig)
        val viewpoint = displays.viewpoint(pose, ArraySeq(on.area))
        for (group <- viewpoint.groups) {
          yours.draw(group.cameras(0), DisplayArea(group.x, group.y, group.width, group.height))
        }
        yours.drawMenu(displays.middleOf(ArraySeq(on.area)))
      }
      told.foreach(rig => Files.writeString(file, rig.text))

      assert(yours.drawn.take(3).map(_.x) == Seq(0, window.width / 3, 2 * window.width / 3) && yours.menus.forall(_ == yours.drawn(1)))
      assert(MonitorRig.parse(Files.readString(file)) == MonitorRig(MonitorCount.Three, width = 0.55))
    }.get
  }
}
