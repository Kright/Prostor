package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.EXTDebugUtils.*
import org.lwjgl.vulkan.VK10.VK_FALSE
import org.lwjgl.vulkan.{VkDebugUtilsMessengerCallbackDataEXT, VkDebugUtilsMessengerCallbackEXT, VkDebugUtilsMessengerCreateInfoEXT}

import java.util.concurrent.ConcurrentLinkedQueue

/** Keeps the warnings and errors of the validation layer and of the driver: they come in a callback of native code, which cannot
 * throw.
 *
 * @param ofOldLayer what a layer without VK_EXT_layer_settings is known to say wrongly is left out */
final class VulkanMessages(ofOldLayer: Boolean = false) extends AutoCloseable {
  private val kept = new ConcurrentLinkedQueue[VulkanValidationException]()

  private val callback = VkDebugUtilsMessengerCallbackEXT.create { (_, _, data, _) =>
    try keep(VkDebugUtilsMessengerCallbackDataEXT.create(data)) catch {
      case e: Throwable => kept.add(new VulkanValidationException(s"a message of Vulkan that could not be read: $e"))
    }
    VK_FALSE
  }

  /** the first one with the others suppressed in it; nothing if none came since the last call */
  def throwKept(): Unit = {
    val first = kept.poll()
    if (first == null) return

    var next = kept.poll()
    while (next != null) {
      first.addSuppressed(next)
      next = kept.poll()
    }
    throw first
  }

  /** Without the general messages: those are of the loader about the machine, an unreadable manifest of a layer for one, and a program
   * must not fail on them. */
  def createInfo(stack: MemoryStack): VkDebugUtilsMessengerCreateInfoEXT = {
    VkDebugUtilsMessengerCreateInfoEXT.calloc(stack).sType$Default()
      .messageSeverity(VK_DEBUG_UTILS_MESSAGE_SEVERITY_WARNING_BIT_EXT | VK_DEBUG_UTILS_MESSAGE_SEVERITY_ERROR_BIT_EXT)
      .messageType(VK_DEBUG_UTILS_MESSAGE_TYPE_VALIDATION_BIT_EXT | VK_DEBUG_UTILS_MESSAGE_TYPE_PERFORMANCE_BIT_EXT)
      .pfnUserCallback(callback)
  }

  /** after the instance: it calls back while it is destroyed too */
  override def close(): Unit = callback.free()

  private def keep(message: VkDebugUtilsMessengerCallbackDataEXT): Unit = {
    // a broken draw repeats until its submit throws
    if (kept.size() >= VulkanMessages.maxKept) return

    val id = message.pMessageIdNameString()
    // the layer about itself: checks inside shaders take a part of the limits of the device
    if (id == "WARNING-Setting-Limit-Adjusted") return

    val text = message.pMessageString()
    if (ofOldLayer && VulkanMessages.isWrongOfOld(id, text)) return

    kept.add(new VulkanValidationException(if (id == null) text else s"$id: $text"))
  }
}


object VulkanMessages {
  inline val maxKept = 64

  /** Layer 1.3.275 takes the clear of a buffer for a copy, in another stage than its barriers name, and holds the resolve of a depth against the draws of the same pass */
  private def isWrongOfOld(id: String | Null, text: String): Boolean = {
    id != null && id.startsWith("SYNC-HAZARD-") &&
      (text.contains("vkCmdFillBuffer") || text.contains("vkCmdEndRendering():") && text.contains("during resolve with resolveMode"))
  }
}
