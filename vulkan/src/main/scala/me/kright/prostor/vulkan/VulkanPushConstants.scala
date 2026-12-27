package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.GpuStruct
import org.lwjgl.vulkan.VK10.nvkCmdPushConstants

import java.lang.foreign.{Arena, MemorySegment}

/** The push constants of the bracket that is open in a list, for dispatches and draws alike: nothing runs with those of another type. */
private[vulkan] final class VulkanPushConstants(list: VulkanCommandList) {
  // the close of a shared arena would wait for all threads
  private val memory = Arena.ofAuto().allocate(VulkanTable.pushBytes, 16)
  private var program: VulkanProgram | Null = null
  private var pushed: GpuStruct[?] | Null = null
  private var isInBracket = false

  def enterBracket(): Unit = {
    isInBracket = true
  }

  /** what was bound and pushed is forgotten */
  def leaveBracket(): Unit = {
    isInBracket = false
    program = null
    pushed = null
  }

  /** @param what is bound now */
  def requireInBracket(what: String): Unit = {
    if (!isInBracket) throw new IllegalStateException(s"the list \"${list.label}\": $what is bound after the end of the bracket")
  }

  def bind(next: VulkanProgram): Unit = {
    requireInBracket(next.label)
    if (next.isClosed) throw new IllegalStateException(s"${next.label} is bound, and it is closed")
    program = next
  }

  /** where the value is written, before [[commit]] */
  def begin(struct: GpuStruct[?]): MemorySegment = {
    bound.pushTypeOf(struct)
    memory
  }

  def commit(struct: GpuStruct[?]): Unit = {
    list.checks.requireGood(bound, bound.pushTypeOf(struct), memory)
    nvkCmdPushConstants(list.vk, list.device.table.pipelineLayout, VulkanTable.pushStages, 0, struct.kind.size, memory.address)
    pushed = struct
  }

  /** before a dispatch or a draw */
  def requirePushed(): Unit = {
    val current = bound
    if (current.takesPush) {
      val struct = pushed
      if (struct == null) throw new IllegalStateException(s"${current.label} runs, and nothing was pushed for it")
      // the push may have been for a program bound before
      current.pushTypeOf(struct)
    }
  }

  private def bound: VulkanProgram = {
    val current = program
    if (current == null) throw new IllegalStateException(s"the list \"${list.label}\": no program is bound")
    current
  }
}
