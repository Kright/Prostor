package me.kright.prostor.vulkan

import me.kright.gametools.util.closeOnFailure
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.KHRSurface.*
import org.lwjgl.vulkan.VK10.{VK_FALSE, VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT, VK_IMAGE_USAGE_TRANSFER_DST_BIT, VK_IMAGE_USAGE_TRANSFER_SRC_BIT}
import org.lwjgl.vulkan.{VkSurfaceCapabilitiesKHR, VkSurfaceFormatKHR}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** the `VkSurfaceKHR` of a window and what the device can do with it; it has one swapchain at a time */
final class VulkanSurface private[vulkan](val label: String, val window: VulkanWindow)(using val device: VulkanDevice) extends AutoCloseable {
  val handle: Long = window.createSurface(device.instance.vk)

  private var currentFormats: ArraySeq[(signal: VulkanSignal, format: VulkanFormat)] = ArraySeq.empty

  /** @param unsyncedMode `VK_PRESENT_MODE_…` without the wait for the display
   * @param usage        `VK_IMAGE_USAGE_…` of the images */
  val (unsyncedMode: Int, usage: Int) = this.closeOnFailure {
    requireShown()
    readFormats()
    (chooseUnsyncedMode(), chooseUsage())
  }

  /** What the images of the window may hold, and in which format. No format of sRGB is among them: what a picture holds is encoded already. */
  def formats: ArraySeq[(signal: VulkanSignal, format: VulkanFormat)] = currentFormats

  /** The system may tell something else than before: a display is switched to HDR, or the window has gone to another one. */
  def readFormats(): Unit = {
    val offered = VulkanCall.list("vkGetPhysicalDeviceSurfaceFormatsKHR", VkSurfaceFormatKHR.malloc(_)) {
      vkGetPhysicalDeviceSurfaceFormatsKHR(device.physical.vk, handle, _, _)
    }((formats, i) => (format = formats.get(i).format(), space = formats.get(i).colorSpace()))

    currentFormats = VulkanSignal.values.to(ArraySeq).flatMap { signal =>
      signal.inWindow.find(format => offered.exists(offer => offer.format == format.vk && offer.space == signal.colorSpace)).map((signal, _))
    }
    if (!currentFormats.exists(_.signal == VulkanSignal.Srgb8)) {
      throw new VulkanException(s"$label: the window has images of VkFormat ${offered.map(_.format).distinct.mkString(", ")}, not of Bgra8 or Rgba8")
    }
  }

  def readCapabilities(into: VkSurfaceCapabilitiesKHR): Unit =
    VulkanCall.check(vkGetPhysicalDeviceSurfaceCapabilitiesKHR(device.physical.vk, handle, into), "vkGetPhysicalDeviceSurfaceCapabilitiesKHR")

  override def close(): Unit = vkDestroySurfaceKHR(device.instance.vk, handle, null)

  private def requireShown(): Unit = {
    val isShown = Using.resource(MemoryStack.stackPush()) { stack =>
      val supported = stack.mallocInt(1)
      VulkanCall.check(vkGetPhysicalDeviceSurfaceSupportKHR(device.physical.vk, device.queue.family, handle, supported), "vkGetPhysicalDeviceSurfaceSupportKHR")
      supported.get(0) != VK_FALSE
    }
    if (!isShown) throw new VulkanException(s"$label: $device shows nothing in this window, another device may")
  }

  private def chooseUnsyncedMode(): Int = Using.resource(MemoryStack.stackPush()) { stack =>
    val count = stack.mallocInt(1)
    VulkanCall.check(vkGetPhysicalDeviceSurfacePresentModesKHR(device.physical.vk, handle, count, null), "vkGetPhysicalDeviceSurfacePresentModesKHR")
    val modes = stack.mallocInt(count.get(0))
    VulkanCall.check(vkGetPhysicalDeviceSurfacePresentModesKHR(device.physical.vk, handle, count, modes), "vkGetPhysicalDeviceSurfacePresentModesKHR")
    val offered = (0 until count.get(0)).map(modes.get(_))
    // FIFO is there always
    ArraySeq(VK_PRESENT_MODE_IMMEDIATE_KHR, VK_PRESENT_MODE_MAILBOX_KHR).find(offered.contains(_)).getOrElse(VK_PRESENT_MODE_FIFO_KHR)
  }

  private def chooseUsage(): Int = Using.resource(MemoryStack.stackPush()) { stack =>
    val can = VkSurfaceCapabilitiesKHR.malloc(stack)
    readCapabilities(can)
    if ((can.supportedUsageFlags() & VK_IMAGE_USAGE_TRANSFER_DST_BIT) == 0) throw new VulkanException(s"$label: $device copies nothing into the images of this window")
    can.supportedUsageFlags() & (VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT)
  }
}
