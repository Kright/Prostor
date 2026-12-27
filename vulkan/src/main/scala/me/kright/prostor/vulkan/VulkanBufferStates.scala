package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK13.*

/** The last write of each buffer one list has written, the reads since then, and the barriers that follow. A buffer that is not here is
 * at rest: readable by all, and read by nobody knows whom, for that is not declared. */
private[vulkan] final class VulkanBufferStates(barriers: VulkanBarriers) {
  private var buffers = new Array[VulkanResource | Null](16)
  /** null once the buffer is at rest again */
  private var writes = new Array[VulkanBufferUse | Null](16)
  /** the stages that have read since the write, each after a barrier of its own */
  private var readers = new Array[Long](16)
  private var count = 0

  /** gathers the barrier before commands that use the buffer so */
  def use(buffer: VulkanResource, wanted: VulkanBufferUse): Unit = {
    val index = indexOf(buffer)
    val last = if (index < 0) null else writes(index)
    if (wanted.writes) {
      if (last == null) barriers.memory(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, VK_ACCESS_2_MEMORY_WRITE_BIT, wanted.stages, wanted.access)
      else barriers.memory(last.stages | readers(index), last.access, wanted.stages, wanted.access)
      val place = if (index < 0) add(buffer) else index
      writes(place) = wanted
      readers(place) = 0
    } else if (last != null && (readers(index) & wanted.stages) == 0) {
      barriers.memory(last.stages, last.access, wanted.stages, wanted.access)
      readers(index) |= wanted.stages
    }
  }

  /** by a shader, and not at rest since: who reads it must say so */
  def isWrittenByCompute(buffer: VulkanResource): Boolean = {
    val index = indexOf(buffer)
    index >= 0 && (writes(index) eq VulkanBufferUse.ComputeWrite)
  }

  /** what copies and clears have written is readable by all commands after them */
  def restCopied(): Unit = {
    var i = 0
    while (i < count) {
      if (writes(i) != null && (writes(i) ne VulkanBufferUse.ComputeWrite)) rest(i, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT)
      i += 1
    }
  }

  /** at the end of the list: all it has written is readable by every command after it, and by the CPU */
  def rest(): Unit = {
    var i = 0
    while (i < count) {
      if (writes(i) != null) rest(i, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT | VK_PIPELINE_STAGE_2_HOST_BIT)
      i += 1
    }
  }

  def clear(): Unit = {
    java.util.Arrays.fill(buffers.asInstanceOf[Array[AnyRef | Null]], 0, count, null)
    count = 0
  }

  private def rest(index: Int, stages: Long): Unit = {
    val last = writes(index).nn
    barriers.memory(last.stages, last.access, stages, VK_ACCESS_2_MEMORY_READ_BIT)
    writes(index) = null
  }

  private def indexOf(buffer: VulkanResource): Int = {
    var i = count - 1
    while (i >= 0 && (buffers(i) ne buffer)) i -= 1
    i
  }

  private def add(buffer: VulkanResource): Int = {
    if (count == buffers.length) {
      buffers = java.util.Arrays.copyOf(buffers.asInstanceOf[Array[AnyRef]], count * 2).asInstanceOf[Array[VulkanResource | Null]]
      writes = java.util.Arrays.copyOf(writes.asInstanceOf[Array[AnyRef]], count * 2).asInstanceOf[Array[VulkanBufferUse | Null]]
      readers = java.util.Arrays.copyOf(readers, count * 2)
    }
    buffers(count) = buffer
    count += 1
    count - 1
  }
}
