package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil.{memGetInt, memPutAddress, memPutInt, memPutLong}
import org.lwjgl.vulkan.KHRSwapchain.{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR, nvkQueuePresentKHR}
import org.lwjgl.vulkan.{VkPresentInfoKHR, VkQueue}

/** The images of windows that the lists of one submit have filled: they wait for it and are shown by one present. */
private[vulkan] final class VulkanPresents {
  import VulkanPresents.untold

  private val images = new java.util.ArrayList[VulkanWindowImage]()

  def count: Int = images.size

  def apply(index: Int): VulkanWindowImage = images.get(index)

  /** before the submit; refuses what would be shown twice, or was shown or closed since the list was recorded */
  def add(list: VulkanCommandList): Unit = {
    var i = 0
    while (i < list.shown.size) {
      val image = list.shown.get(i)
      if (!image.isHeld || images.contains(image)) {
        throw new IllegalStateException(s"the list \"${list.label}\" shows in ${image.image.label}, " +
          (if (image.isHeld) "and so does another list of this submit" else "which the window has back since the list was recorded"))
      }
      images.add(image)
      i += 1
    }
  }

  /** After the submit that signals the semaphores, under the lock of the queue; each swapchain hears how it went, and an error that is
   * not of a window is thrown. By addresses: with the buffers of LWJGL HotSpot sometimes left 248 bytes a frame. */
  def present(queue: VkQueue): Unit = {
    val stack = MemoryStack.stackPush()
    try {
      val longs = images.size * 8
      val ints = images.size * 4
      val semaphores = stack.nmalloc(8, longs)
      val swapchains = stack.nmalloc(8, longs)
      val indices = stack.nmalloc(4, ints)
      val results = stack.nmalloc(4, ints)
      var i = 0
      while (i < images.size) {
        val image = images.get(i)
        memPutLong(semaphores + i * 8L, image.drawn)
        memPutLong(swapchains + i * 8L, image.swapchain.handle)
        memPutInt(indices + i * 4L, image.index)
        memPutInt(results + i * 4L, untold)
        i += 1
      }
      val info = stack.ncalloc(VkPresentInfoKHR.ALIGNOF, 1, VkPresentInfoKHR.SIZEOF)
      memPutInt(info + VkPresentInfoKHR.STYPE, VK_STRUCTURE_TYPE_PRESENT_INFO_KHR)
      memPutInt(info + VkPresentInfoKHR.WAITSEMAPHORECOUNT, images.size)
      memPutAddress(info + VkPresentInfoKHR.PWAITSEMAPHORES, semaphores)
      memPutInt(info + VkPresentInfoKHR.SWAPCHAINCOUNT, images.size)
      memPutAddress(info + VkPresentInfoKHR.PSWAPCHAINS, swapchains)
      memPutAddress(info + VkPresentInfoKHR.PIMAGEINDICES, indices)
      memPutAddress(info + VkPresentInfoKHR.PRESULTS, results)
      val result = nvkQueuePresentKHR(queue, info)

      i = 0
      while (i < images.size) {
        val ofWindow = memGetInt(results + i * 4L)
        images.get(i).swapchain.presented(if (ofWindow == untold) result else ofWindow)
        i += 1
      }
    } finally stack.close()
  }

  def clear(): Unit = images.clear()
}


private object VulkanPresents {
  /** no result of Vulkan: the call has failed before it came to the windows */
  private inline val untold = Int.MinValue
}
