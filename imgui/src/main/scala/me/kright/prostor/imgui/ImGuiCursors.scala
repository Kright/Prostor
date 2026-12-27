package me.kright.prostor.imgui

import imgui.flag.ImGuiMouseCursor
import me.kright.prostor.glfw.GlfwWindow
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.system.MemoryUtil.NULL

/** the cursors ImGui asks for, those of the system */
private[imgui] final class ImGuiCursors(window: GlfwWindow) extends AutoCloseable {
  /** by `ImGuiMouseCursor`; `NULL`, the arrow, for those the system does not have */
  private val handles = new Array[Long](ImGuiMouseCursor.COUNT)
  private var shown = ImGuiMouseCursor.Arrow

  handles(ImGuiMouseCursor.TextInput) = glfwCreateStandardCursor(GLFW_IBEAM_CURSOR)
  handles(ImGuiMouseCursor.ResizeAll) = glfwCreateStandardCursor(GLFW_RESIZE_ALL_CURSOR)
  handles(ImGuiMouseCursor.ResizeNS) = glfwCreateStandardCursor(GLFW_RESIZE_NS_CURSOR)
  handles(ImGuiMouseCursor.ResizeEW) = glfwCreateStandardCursor(GLFW_RESIZE_EW_CURSOR)
  handles(ImGuiMouseCursor.ResizeNESW) = glfwCreateStandardCursor(GLFW_RESIZE_NESW_CURSOR)
  handles(ImGuiMouseCursor.ResizeNWSE) = glfwCreateStandardCursor(GLFW_RESIZE_NWSE_CURSOR)
  handles(ImGuiMouseCursor.Hand) = glfwCreateStandardCursor(GLFW_POINTING_HAND_CURSOR)
  handles(ImGuiMouseCursor.NotAllowed) = glfwCreateStandardCursor(GLFW_NOT_ALLOWED_CURSOR)
  // a cursor that is not there is no error for whoever asks for the last one
  glfwGetError(null)

  /** @param cursor of `ImGuiMouseCursor`, `None` too: hiding is `GlfwMouse.isCaptured` */
  def show(cursor: Int): Unit = if (cursor != shown) {
    shown = cursor
    glfwSetCursor(window.handle, if (cursor < 0) NULL else handles(cursor))
  }

  override def close(): Unit = {
    glfwSetCursor(window.handle, NULL)
    handles.foreach(handle => if (handle != NULL) glfwDestroyCursor(handle))
  }
}
