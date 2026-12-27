package me.kright.prostor.vulkan

import org.lwjgl.vulkan.KHRSwapchain.VK_IMAGE_LAYOUT_PRESENT_SRC_KHR
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK13.*

/** What commands do with a part of an image: the layout it is in then, and what a barrier before and after them names.
 *
 * @param stages `VK_PIPELINE_STAGE_2_…`
 * @param access `VK_ACCESS_2_…`; of shaders those of the first Vulkan: the driver of Intel for Windows does nothing for `SHADER_SAMPLED_READ` and its like, DESIGN.md
 * @param writes over what was there, so two such uses need a barrier between them though the layout stays */
enum VulkanImageUse(val layout: Int, val stages: Long, val access: Long, val writes: Boolean) derives CanEqual {
  /** by any shader */
  case Sampled extends VulkanImageUse(VK_IMAGE_LAYOUT_READ_ONLY_OPTIMAL,
    VK_PIPELINE_STAGE_2_VERTEX_SHADER_BIT | VK_PIPELINE_STAGE_2_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT,
    VK_ACCESS_2_SHADER_READ_BIT, writes = false)
  /** of a copy, a blit, a resolve by command */
  case CopySource extends VulkanImageUse(VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
    VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_READ_BIT, writes = false)
  /** of the same and of a clear by command */
  case CopyDestination extends VulkanImageUse(VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
    VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, writes = true)
  /** both, of a copy from one part of a mip into another */
  case CopyWithin extends VulkanImageUse(VK_IMAGE_LAYOUT_GENERAL,
    VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_READ_BIT | VK_ACCESS_2_TRANSFER_WRITE_BIT, writes = true)
  /** written by compute, `storages` of the table; what was there is read through [[Sampled]] only */
  case Storage extends VulkanImageUse(VK_IMAGE_LAYOUT_GENERAL,
    VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT, VK_ACCESS_2_SHADER_WRITE_BIT, writes = true)
  /** a colour a pass draws or resolves into */
  case ColorTarget extends VulkanImageUse(VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,
    VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT, VK_ACCESS_2_COLOR_ATTACHMENT_READ_BIT | VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT, writes = true)
  /** the depth of a pass; Vulkan resolves it in the stage of colours, as colours */
  case DepthTarget extends VulkanImageUse(VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL,
    VK_PIPELINE_STAGE_2_EARLY_FRAGMENT_TESTS_BIT | VK_PIPELINE_STAGE_2_LATE_FRAGMENT_TESTS_BIT | VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT,
    VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK_ACCESS_2_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT | ColorTarget.access, writes = true)
  /** The rest of the images of a window. No access, the window gives them back to the CPU; the stage is that of the copy before it and not
   * none, for through it the present is ordered after the submit. */
  case Present extends VulkanImageUse(VK_IMAGE_LAYOUT_PRESENT_SRC_KHR,
    VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_NONE, writes = false)
}
