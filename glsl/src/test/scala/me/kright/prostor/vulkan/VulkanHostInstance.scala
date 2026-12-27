package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.EXTDebugUtils.*
import org.lwjgl.vulkan.EXTValidationFeatures.*
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK13.VK_API_VERSION_1_3

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The instance of a program with an engine of its own, by plain calls of LWJGL, under validation. */
final class VulkanHostInstance(version: Int = VK_API_VERSION_1_3,
                               extensions: ArraySeq[String] = ArraySeq(VK_EXT_DEBUG_UTILS_EXTENSION_NAME)) extends AutoCloseable {
  private val scope = new CloseableScope

  /** what the layer says to the program itself */
  val messages: VulkanMessages = scope(new VulkanMessages)

  val vk: VkInstance = Using.resource(MemoryStack.stackPush()) { stack =>
    val application = VkApplicationInfo.calloc(stack).sType$Default().apiVersion(version)
    val checks = VkValidationFeaturesEXT.calloc(stack).sType$Default()
      .pEnabledValidationFeatures(stack.ints(VK_VALIDATION_FEATURE_ENABLE_SYNCHRONIZATION_VALIDATION_EXT))
    val info = VkInstanceCreateInfo.calloc(stack).sType$Default()
      .pNext(checks)
      .pApplicationInfo(application)
      .ppEnabledLayerNames(stack.pointers(stack.UTF8(VulkanInstance.validationLayer)))
      .ppEnabledExtensionNames(VulkanInstance.pointersTo(extensions, stack))
    // for the messages of the end of the instance
    if (extensions.contains(VK_EXT_DEBUG_UTILS_EXTENSION_NAME)) info.pNext(messages.createInfo(stack))
    val made = stack.mallocPointer(1)
    VulkanCall.check(vkCreateInstance(info, null, made), "vkCreateInstance")
    new VkInstance(made.get(0), info)
  }
  scope.onClose(vkDestroyInstance(vk, null))

  if (extensions.contains(VK_EXT_DEBUG_UTILS_EXTENSION_NAME)) {
    val messenger = VulkanCall.handle("vkCreateDebugUtilsMessengerEXT")((stack, made) => vkCreateDebugUtilsMessengerEXT(vk, messages.createInfo(stack), null, made))
    scope.onClose(vkDestroyDebugUtilsMessengerEXT(vk, messenger, null))
  }

  override def close(): Unit = {
    scope.close()
    messages.throwKept()
  }
}
