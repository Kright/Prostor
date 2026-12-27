package me.kright.prostor.engine

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glfw.GlfwWindow
import me.kright.prostor.imgui.{ImGuiInput, ImGuiPanels}
import me.kright.prostor.tone.Screen
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** Panels of ImGui over what a window shows, of whatever size it is.
 *
 * @param window that they hear; null for panels that are only drawn */
final class WindowPanels(compiler: ShaderCompiler, window: GlfwWindow | Null)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val imgui: ImGuiPanels = scope.addOrCloseScope(new ImGuiPanels("panels", compiler, VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8)),
    scale = if (window == null) 1.0 else window.scale))
  private val input: ImGuiInput | Null = if (window == null) null else scope.addOrCloseScope(new ImGuiInput(imgui, window))
  private var isBegun = false
  /** over the image it was last drawn into */
  private var over: VulkanRenderPass | Null = null

  /** After `Glfw.poll`; from here to [[end]] the program calls `ImGui`. A frame that an exception left open is ended. */
  def begin(width: Int, height: Int, dt: Double): Unit = {
    end()
    if (input != null) input.begin()
    imgui.begin(width, height, dt)
    isBegun = true
  }

  /** nothing without a [[begin]] */
  def end(): Unit = if (isBegun) {
    isBegun = false
    imgui.end()
    if (input != null) input.showCursor()
  }

  /** @param shown  encoded for `screen` already */
  def draw(list: VulkanCommandList, shown: VulkanImage, screen: Screen = Screen.neutral): Unit = {
    var pass = over
    if (pass == null || (pass.views(0).image ne shown)) {
      pass = new VulkanRenderPass("panels", ArraySeq(VulkanAttachment(shown.whole, VulkanLoad.Keep)))
      over = pass
    }
    list.render(pass)(render => imgui.draw(list, render, screen.signal, screen.paperLight))
  }

  override def close(): Unit = {
    end()
    scope.close()
  }
}
