package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.model.{Material, Model, SolidMesh}
import me.kright.prostor.vulkan.{VulkanException, VulkanFeature, VulkanNeeds}
import org.lwjgl.system.Configuration

import scala.util.Using

/** Another process of [[NativesSuite]]: a program that says what it needs, draws a frame with panels, and tells where the natives of LWJGL
 * came from. `window` wants one, `model` has one, `no panels` calls ImGui without them. */
object NativesTestProgram {
  val noDevice = 3

  def main(args: Array[String]): Unit = {
    val (hasWindow, hasModel, hasPanels) = (args.contains("window"), args.contains("model"), !args.contains("no panels"))
    // what a scene cannot do without is given up only where there is none
    val needs = if (hasModel) VulkanNeeds() else VulkanNeeds(without = Set(VulkanFeature.DepthClamp))
    try Using.resource(new ProstorApp("test", 32, 32, if (hasWindow) null else new HeadlessRun(1), panels = hasPanels, needs = needs,
      cache = null)) { app =>
      if (hasModel) app.build("box")(Model(SolidMesh.box("box", Pga3dAABB(Pga3dPoint(-1, -1, -1), Pga3dPoint(1, 1, 1))), Material("paint")))
      assert(app.nextFrame())
      ImGui.begin("panel")
      ImGui.end()
      app.draw(app.look(Pga3dMotor.id))(_ => ())
      println(Configuration.LIBRARY_PATH.get())
    } catch {
      case e: VulkanException =>
        println(e.getMessage)
        System.exit(noDevice)
    }
  }
}
