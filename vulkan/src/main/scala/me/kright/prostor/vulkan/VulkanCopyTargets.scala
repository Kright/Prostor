package me.kright.prostor.vulkan

/** where the copies since the last barrier went: two into the same bytes need a barrier between them */
private[vulkan] final class VulkanCopyTargets {
  private val buffers = new Array[Long](VulkanCopyTargets.capacity)
  private val firsts = new Array[Long](VulkanCopyTargets.capacity)
  private val ends = new Array[Long](VulkanCopyTargets.capacity)
  private var count = 0

  /** @return whether a barrier must come before the copy: it overlaps, or there is no more room to remember */
  def add(to: VulkanBufferPart): Boolean = {
    val needsBarrier = count == VulkanCopyTargets.capacity || overlaps(to)
    if (needsBarrier) clear()
    buffers(count) = to.raw.handle
    firsts(count) = to.firstByte
    ends(count) = to.firstByte + to.bytes
    count += 1
    needsBarrier
  }

  def clear(): Unit = {
    count = 0
  }

  private def overlaps(to: VulkanBufferPart): Boolean = {
    var i = 0
    while (i < count) {
      if (buffers(i) == to.raw.handle && firsts(i) < to.firstByte + to.bytes && to.firstByte < ends(i)) return true
      i += 1
    }
    false
  }
}


private[vulkan] object VulkanCopyTargets {
  private inline val capacity = 64
}
