package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil.{memGetInt, memPutLong}
import org.lwjgl.vulkan.EXTHdrMetadata.vkSetHdrMetadataEXT
import org.lwjgl.vulkan.KHRSurface.{VK_ERROR_SURFACE_LOST_KHR, VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR}
import org.lwjgl.vulkan.KHRSwapchain.*
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.{VkFenceCreateInfo, VkHdrMetadataEXT, VkSemaphoreCreateInfo, VkSurfaceCapabilitiesKHR, VkSwapchainCreateInfoKHR}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The images of a window at one size, of one signal and in one present mode. The owner of the queue only; closed when the GPU has done with it.
 *
 * @param can      the answer of the surface now
 * @param format   that the surface has for `signal`
 * @param mode     `VK_PRESENT_MODE_…`
 * @param replaced the swapchain of the surface before this one, null for none */
final class VulkanSwapchain private[vulkan](val surface: VulkanSurface,
                                            can: VkSurfaceCapabilitiesKHR,
                                            val width: Int,
                                            val height: Int,
                                            val signal: VulkanSignal,
                                            val format: VulkanFormat,
                                            val mode: Int,
                                            replaced: VulkanSwapchain | Null) extends AutoCloseable {
  private given device: VulkanDevice = surface.device
  private val scope = new CloseableScope

  val handle: Long = VulkanCall.handle("vkCreateSwapchainKHR") { (stack, made) =>
    // the fewest images the surface takes: one more is a frame more between the input and the display
    val info = VkSwapchainCreateInfoKHR.calloc(stack).sType$Default()
      .surface(surface.handle)
      .minImageCount(can.minImageCount())
      .imageFormat(format.vk)
      .imageColorSpace(signal.colorSpace)
      .imageArrayLayers(1)
      .imageUsage(surface.usage)
      .imageSharingMode(VK_SHARING_MODE_EXCLUSIVE)
      .preTransform(VulkanSwapchain.transformOf(can.supportedTransforms(), can.currentTransform()))
      .compositeAlpha(Integer.lowestOneBit(can.supportedCompositeAlpha()))
      .presentMode(mode)
      .clipped(true)
      .oldSwapchain(if (replaced == null) VK_NULL_HANDLE else replaced.handle)
    info.imageExtent().set(width, height)
    vkCreateSwapchainKHR(device.vk, info, null, made)
  }
  scope.onClose(vkDestroySwapchainKHR(device.vk, handle, null))

  /** signalled when the display has let the taken image go */
  private val released: Long = scope.closeOnFailure(VulkanCall.handle("vkCreateFence") { (stack, made) =>
    vkCreateFence(device.vk, VkFenceCreateInfo.calloc(stack).sType$Default(), null, made)
  })
  scope.onClose(vkDestroyFence(device.vk, released, null))

  private[vulkan] val images: ArraySeq[VulkanWindowImage] = scope.closeOnFailure(imageHandles().zipWithIndex.map(imageOf(_, _)))

  private var current: VulkanWindowImage | Null = null
  private var isReleased = false
  private var currentState = VulkanSwapchainState.Good

  def state: VulkanSwapchainState = currentState

  /** given by the window and not shown yet, the display may still read it */
  private[vulkan] def taken: VulkanWindowImage | Null = current

  /** Waits on the CPU until the display has let an image go. NVIDIA gives one at once that is still shown: behind a semaphore instead
   * of this fence the CPU would run four frames ahead of the display.
   *
   * @return null when there is none in time, or by the [[state]] never will be */
  private[vulkan] def acquire(timeoutNs: Long): VulkanWindowImage | Null = {
    val deadline = System.nanoTime() + timeoutNs
    if (current == null && !take(timeoutNs)) return null
    if (!isReleased) isReleased = awaitReleased(Math.max(0, deadline - System.nanoTime()))
    if (isReleased) current else null
  }

  private[vulkan] def fits(width: Int, height: Int, signal: VulkanSignal, mode: Int): Boolean =
    this.width == width && this.height == height && this.signal == signal && this.mode == mode && state != VulkanSwapchainState.OutOfDate

  /** the surface says that the size is still right */
  private[vulkan] def approve(): Unit = {
    currentState = VulkanSwapchainState.Good
  }

  /** What a display of HDR hears of the pictures, cd/m²; nothing of sRGB or without [[VulkanFeature.HdrMetadata]]. */
  private[vulkan] def tellLight(peak: Double, black: Double): Unit = if (signal.isHdr && device.has(VulkanFeature.HdrMetadata)) {
    Using.resource(MemoryStack.stackPush()) { stack =>
      val light = VkHdrMetadataEXT.calloc(1, stack).sType$Default()
        .maxLuminance(peak.toFloat)
        .minLuminance(black.toFloat)
        // the mean of a frame is left at 0, nobody knows it
        .maxContentLightLevel(peak.toFloat)
      // the colours of a picture are within Rec. 709
      light.displayPrimaryRed().set(0.64f, 0.33f)
      light.displayPrimaryGreen().set(0.3f, 0.6f)
      light.displayPrimaryBlue().set(0.15f, 0.06f)
      light.whitePoint().set(0.3127f, 0.329f)
      vkSetHdrMetadataEXT(device.vk, stack.longs(handle), light)
    }
  }

  /** @param result of the present of the taken image */
  private[vulkan] def presented(result: Int): Unit = {
    current = null
    hear(result, "vkQueuePresentKHR")
  }

  override def close(): Unit = {
    // A second is for a monitor that sleeps; a fence that is still waited for is not destroyed. Whatever comes of the wait, a lost device
    // too, all of it is freed.
    if (current != null && !isReleased) vkWaitForFences(device.vk, released, true, VulkanSwapchain.closeTimeoutNs)
    current = null
    currentState = VulkanSwapchainState.OutOfDate
    scope.close()
  }

  override def toString: String = s"${width}x$height $signal in $format, ${images.length} images"

  /** @return whether the call has done what it is for */
  private def hear(result: Int, function: String): Boolean = {
    result match {
      case VK_SUBOPTIMAL_KHR => currentState = VulkanSwapchainState.Suboptimal
      case VK_ERROR_OUT_OF_DATE_KHR => currentState = VulkanSwapchainState.OutOfDate
      case VK_ERROR_SURFACE_LOST_KHR => currentState = VulkanSwapchainState.SurfaceLost
      case VK_TIMEOUT | VK_NOT_READY => ()
      case _ => VulkanCall.check(result, function)
    }
    result == VK_SUCCESS || result == VK_SUBOPTIMAL_KHR
  }

  /** By addresses, as [[awaitReleased]]: a buffer of LWJGL is 56 bytes, which HotSpot sometimes leaves in every frame. */
  private def take(timeoutNs: Long): Boolean = {
    val stack = MemoryStack.stackPush()
    try {
      val index = stack.nmalloc(4, 4)
      val isTaken = hear(nvkAcquireNextImageKHR(device.vk, handle, timeoutNs, VK_NULL_HANDLE, released, index), "vkAcquireNextImageKHR")
      if (isTaken) {
        current = images(memGetInt(index))
        isReleased = false
      }
      isTaken
    } finally stack.close()
  }

  private def awaitReleased(timeoutNs: Long): Boolean = {
    val stack = MemoryStack.stackPush()
    try {
      val fence = stack.nmalloc(8, 8)
      memPutLong(fence, released)
      val result = nvkWaitForFences(device.vk, 1, fence, VK_TRUE, timeoutNs)
      if (result == VK_TIMEOUT) return false
      VulkanCall.check(result, "vkWaitForFences")
      VulkanCall.check(nvkResetFences(device.vk, 1, fence), "vkResetFences")
      true
    } finally stack.close()
  }

  private def imageHandles(): ArraySeq[Long] = Using.resource(MemoryStack.stackPush()) { stack =>
    val count = stack.mallocInt(1)
    VulkanCall.check(vkGetSwapchainImagesKHR(device.vk, handle, count, null), "vkGetSwapchainImagesKHR")
    val handles = stack.mallocLong(count.get(0))
    VulkanCall.check(vkGetSwapchainImagesKHR(device.vk, handle, count, handles), "vkGetSwapchainImagesKHR")
    ArraySeq.tabulate(count.get(0))(handles.get(_))
  }

  private def imageOf(handle: Long, index: Int): VulkanWindowImage = {
    val info = VulkanImageInfo(s"${surface.label}/image $index", format, width, height, target = true)
    val image = VulkanImage.foreign(info, handle, VulkanImageUse.Present)
    // a leak is told of the window, not of each image
    device.lifetimes.leave(image)
    scope.onClose(image.closeNow())
    val drawn = VulkanCall.handle("vkCreateSemaphore") { (stack, made) =>
      vkCreateSemaphore(device.vk, VkSemaphoreCreateInfo.calloc(stack).sType$Default(), null, made)
    }
    scope.onClose(vkDestroySemaphore(device.vk, drawn, null))
    new VulkanWindowImage(this, index, image, drawn)
  }
}


object VulkanSwapchain {
  private inline val closeTimeoutNs = 1_000_000_000L

  /** The picture is upright, and the system turns it for a display that is mounted on its side: the current transform would say that it is
   * turned already. */
  private[vulkan] def transformOf(supported: Int, current: Int): Int =
    if ((supported & VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR) != 0) VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR else current
}
