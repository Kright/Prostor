package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.GpuStruct

/** A command of [[VulkanRenderCommands.drawIndirect]], laid out as Vulkan reads it; all zeros draw nothing.
 *
 * @param firstIndex    among those of [[VulkanRenderCommands.indices]]
 * @param vertexOffset  is added to each index
 * @param firstInstance the first `gl_InstanceIndex` */
final case class DrawIndexed(indexCount: Int, instanceCount: Int, firstIndex: Int, vertexOffset: Int, firstInstance: Int) derives GpuStruct, CanEqual
