package me.kright.prostor.vulkan

/** one of the images of a [[VulkanSwapchain]]
 *
 * @param drawn the semaphore between the submit that fills the image and its present. One for an image, not for a frame: that the window is
 *              done with it is known only when it gives the image out again. */
private[vulkan] final class VulkanWindowImage(val swapchain: VulkanSwapchain, val index: Int, val image: VulkanImage, val drawn: Long) {
  /** given by the window and not shown yet */
  def isHeld: Boolean = swapchain.taken eq this
}
