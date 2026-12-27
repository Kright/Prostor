package me.kright.prostor.scene.question

import me.kright.prostor.scene.DrawBucket
import me.kright.prostor.vulkan.{VulkanPipeline, VulkanRenderPass}
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

/** Numbers in place of the light.
 *
 * @param data       what their shaders read as `push.reflections`
 * @param pipelineOf is told whether it is for objects in the middle of a switch */
private[scene] final class ViewedDraws(val pass: VulkanRenderPass, val data: GpuUntypedAddress, val pipelineOf: (DrawBucket, Boolean) => VulkanPipeline)
