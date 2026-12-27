package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.vkCmdDrawIndexedIndirect
import org.lwjgl.vulkan.VK12.vkCmdDrawIndexedIndirectCount
import org.lwjgl.vulkan.VkCommandBuffer

/** How a device draws commands whose number the GPU has written: by that number, or all there is room for.
 *
 * @param readsCounts [[VulkanFeature.DrawIndirectCount]]
 * @param atOnce      commands one call takes */
private[vulkan] final class VulkanIndirectDraws(readsCounts: Boolean, atOnce: Int) {
  /** If not, those the GPU has not written must be empty. It is asked of the whole buffer, so a slice that is cleared and another one
   * that is drawn get the same answer. */
  def isCounted(draws: VulkanBuffer[DrawIndexed]): Boolean = isCounted(draws.count)

  /** of a buffer of so many commands */
  def isCounted(commands: Int): Boolean = readsCounts && commands <= atOnce

  def record(commands: VkCommandBuffer, draws: VulkanBuffer[DrawIndexed], first: Int, most: Int, counts: VulkanBuffer[Int] | Null, countAt: Int): Unit = {
    val step = draws.elementBytes
    val firstByte = first.toLong * step
    if (counts != null && isCounted(draws)) {
      vkCmdDrawIndexedIndirectCount(commands, draws.handle, firstByte, counts.handle, countAt.toLong * counts.elementBytes, most, step)
      return
    }
    var drawn = 0
    while (drawn < most) {
      val next = Math.min(atOnce, most - drawn)
      vkCmdDrawIndexedIndirect(commands, draws.handle, firstByte + drawn.toLong * step, next, step)
      drawn += next
    }
  }
}
