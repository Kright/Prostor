package me.kright.prostor.scene.gpu

import me.kright.prostor.scene.given
import me.kright.prostor.vulkan.struct.GpuStruct
import me.kright.prostor.vulkan.{VulkanBuffer, VulkanDevice}

/** A buffer written anew by each list that has it, so a longer one takes its place without a copy. */
private[prostor] final class ScratchBuffer[T](label: String)(using GpuStruct[T], VulkanDevice) extends AutoCloseable {
  private var longest: VulkanBuffer[T] | Null = null

  /** of `count` elements at least, twice as long as before if it was too short; what was in it may be lost */
  def reserve(count: Int): VulkanBuffer[T] = {
    val before = longest
    longerThan(count, if (before == null) 0 else Math.min(before.count * 2L, Int.MaxValue).toInt)
  }

  /** The same without doubling: for a need that grows by large steps already. In a pool the size is that of the largest need then, whichever list has got which buffer. */
  def fit(count: Int): VulkanBuffer[T] = longerThan(count, least = 0)

  private def longerThan(count: Int, least: Int): VulkanBuffer[T] = {
    val before = longest
    if (before != null && before.count >= count) before
    else {
      val made = new VulkanBuffer[T](label, Math.max(count, least))
      longest = made
      if (before != null) before.close()
      made
    }
  }

  /** the last one that was given */
  def buffer: VulkanBuffer[T] = longest.nn

  override def close(): Unit = {
    val last = longest
    if (last != null) last.close()
  }
}
