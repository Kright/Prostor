package me.kright.prostor.vulkan

import org.lwjgl.vulkan.KHRSynchronization2.VK_PIPELINE_STAGE_2_ACCELERATION_STRUCTURE_BUILD_BIT_KHR
import org.lwjgl.vulkan.VK13.*

/** What commands do with a buffer, and what a barrier before and after them names. No two uses share a stage.
 *
 * @param stages `VK_PIPELINE_STAGE_2_…`
 * @param access `VK_ACCESS_2_…`, chosen as in [[VulkanImageUse]] */
enum VulkanBufferUse(val stages: Long, val access: Long, val writes: Boolean) derives CanEqual {
  case ComputeRead extends VulkanBufferUse(VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT, VK_ACCESS_2_SHADER_READ_BIT, writes = false)
  /** a shader reads what it writes too, by atomics for one */
  case ComputeWrite extends VulkanBufferUse(VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT,
    VK_ACCESS_2_SHADER_READ_BIT | VK_ACCESS_2_SHADER_WRITE_BIT, writes = true)
  /** by the vertex and the fragment shaders of a pass, and by indirect commands, a `vkCmdDispatchIndirect` too */
  case DrawRead extends VulkanBufferUse(
    VK_PIPELINE_STAGE_2_DRAW_INDIRECT_BIT | VK_PIPELINE_STAGE_2_VERTEX_SHADER_BIT | VK_PIPELINE_STAGE_2_FRAGMENT_SHADER_BIT,
    VK_ACCESS_2_INDIRECT_COMMAND_READ_BIT | VK_ACCESS_2_SHADER_READ_BIT, writes = false)
  /** by what builds structures for rays, on a device with [[VulkanFeature.RayQuery]] */
  case BuildRead extends VulkanBufferUse(VK_PIPELINE_STAGE_2_ACCELERATION_STRUCTURE_BUILD_BIT_KHR, VK_ACCESS_2_SHADER_READ_BIT, writes = false)
  case CopySource extends VulkanBufferUse(VK_PIPELINE_STAGE_2_COPY_BIT, VK_ACCESS_2_TRANSFER_READ_BIT, writes = false)
  case CopyDestination extends VulkanBufferUse(VK_PIPELINE_STAGE_2_COPY_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, writes = true)
  /** by `vkCmdFillBuffer`, `vkCmdUpdateBuffer` */
  case Clear extends VulkanBufferUse(VK_PIPELINE_STAGE_2_CLEAR_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, writes = true)
}
