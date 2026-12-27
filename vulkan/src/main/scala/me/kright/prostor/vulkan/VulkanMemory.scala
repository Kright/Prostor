package me.kright.prostor.vulkan

import org.lwjgl.util.vma.Vma.*

/** where a buffer lies
 *
 * @param access flags of VMA */
enum VulkanMemory(val access: Int) derives CanEqual {
  /** not mapped, filled by copies and by shaders */
  case Gpu extends VulkanMemory(0)
  /** mapped; the CPU writes it in order and does not read */
  case CpuWrite extends VulkanMemory(VMA_ALLOCATION_CREATE_HOST_ACCESS_SEQUENTIAL_WRITE_BIT | VMA_ALLOCATION_CREATE_MAPPED_BIT)
  /** mapped and cached */
  case CpuRead extends VulkanMemory(VMA_ALLOCATION_CREATE_HOST_ACCESS_RANDOM_BIT | VMA_ALLOCATION_CREATE_MAPPED_BIT)

  def isMapped: Boolean = this != Gpu
}
