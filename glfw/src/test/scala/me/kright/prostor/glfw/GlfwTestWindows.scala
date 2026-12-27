package me.kright.prostor.glfw

import me.kright.prostor.vulkan.{VulkanException, VulkanTestWindow, VulkanTestWindows}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** windows on the desktop; without one the tests are cancelled */
trait GlfwTestWindows extends VulkanTestWindows {
  private var started: Glfw | Null = null

  protected def glfw: Glfw = {
    if (started == null) started = new Glfw
    started.nn
  }

  /** suites are made all at once and run in turn: GLFW is not left started */
  override protected def instanceExtensions: ArraySeq[String] = {
    try Using.resource(new Glfw)(_.surfaceExtensions) catch {
      case e: GlfwException => throw new VulkanException("no windows here", e)
    }
  }

  override protected def open(width: Int, height: Int): VulkanTestWindow = new GlfwTestWindow(glfw, width, height, isVisible = true)

  override protected def poll(): Unit = glfw.poll()

  override def afterAll(): Unit = {
    try super.afterAll()
    finally {
      val left = started
      if (left != null) left.close()
    }
  }
}
