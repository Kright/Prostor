package me.kright.prostor.vulkan

import org.lwjgl.vulkan.KHRAccelerationStructure.*

/** @param of    what a [[VulkanStructure]] is built of
 *  @param vk    `VK_ACCELERATION_STRUCTURE_TYPE_…`
 *  @param flags `VK_BUILD_ACCELERATION_STRUCTURE_…`; built for a fast search: a faster building saved 0.007 ms and cost 0.4 (4080) */
enum VulkanStructureKind(val of: String, val vk: Int, val flags: Int) derives CanEqual {
  case Triangles extends VulkanStructureKind("triangles", VK_ACCELERATION_STRUCTURE_TYPE_BOTTOM_LEVEL_KHR,
    VK_BUILD_ACCELERATION_STRUCTURE_PREFER_FAST_TRACE_BIT_KHR | VK_BUILD_ACCELERATION_STRUCTURE_ALLOW_COMPACTION_BIT_KHR)
  /** of vertices that move: [[VulkanStructureBuilder.refit]]. Such a one is not made smaller, for a copy would have to be made anew whenever it is built anew */
  case MovingTriangles extends VulkanStructureKind("triangles that move", VK_ACCELERATION_STRUCTURE_TYPE_BOTTOM_LEVEL_KHR,
    VK_BUILD_ACCELERATION_STRUCTURE_PREFER_FAST_TRACE_BIT_KHR | VK_BUILD_ACCELERATION_STRUCTURE_ALLOW_UPDATE_BIT_KHR)
  case Instances extends VulkanStructureKind("instances", VK_ACCELERATION_STRUCTURE_TYPE_TOP_LEVEL_KHR, VK_BUILD_ACCELERATION_STRUCTURE_PREFER_FAST_TRACE_BIT_KHR)
}
