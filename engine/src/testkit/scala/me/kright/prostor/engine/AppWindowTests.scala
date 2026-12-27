package me.kright.prostor.engine

import me.kright.prostor.view.{ClearNoon, Environment}
import me.kright.prostor.glfw.{GlfwException, GlfwTestWindow}
import me.kright.prostor.glsl.GlslReplacement
import me.kright.prostor.vulkan.*

import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq

/** programs with a window: small, on the desktop for a moment, of so many pixels whatever its scale is */
trait AppWindowTests extends ProstorAppTests {
  protected def windowApp(card: VulkanPhysicalDevice, panels: Boolean = false, inspector: Boolean = false, executor: Executor = ForkJoinPool.commonPool,
                          environment: Environment = ClearNoon(), shaders: ArraySeq[GlslReplacement] = ArraySeq.empty, hasRays: Boolean = false): ProstorApp =
    try {
      val app = new ProstorApp("test", 96, 64, panels = panels, inspector = inspector, environment = environment, validation = VulkanValidation.Core,
        card = sameAs(card), windowHints = () => GlfwTestWindow.hint(isVisible = true), shaders = shaders, executor = executor, cache = null, hasRays = hasRays)
      // NVIDIA shows a frame a second on a monitor that sleeps
      app.settings = app.settings.copy(vsync = false)
      GlfwTestWindow.resize(app.window.nn, 96, 64)
      app
    } catch {
      case e: GlfwException => cancel(e)
      case e: VulkanException if e.getMessage.nn.contains("VK_KHR_swapchain") => cancel(e)
    }

  protected def addWindow(app: ProstorApp, width: Int, height: Int): AppWindow = {
    val added = app.addWindow(width, height)
    GlfwTestWindow.resize(added.window.nn, width, height)
    added
  }
}
