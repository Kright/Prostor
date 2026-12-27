package me.kright.prostor.vulkan

import org.lwjgl.util.spvc.Spv.{SpvExecutionModelFragment, SpvExecutionModelGLCompute, SpvExecutionModelVertex}
import org.lwjgl.vulkan.VK10.{VK_SHADER_STAGE_COMPUTE_BIT, VK_SHADER_STAGE_FRAGMENT_BIT, VK_SHADER_STAGE_VERTEX_BIT}

/** @param executionModel `SpvExecutionModel…` */
enum VulkanShaderStage(val vk: Int, val executionModel: Int) derives CanEqual {
  case Vertex extends VulkanShaderStage(VK_SHADER_STAGE_VERTEX_BIT, SpvExecutionModelVertex)
  case Fragment extends VulkanShaderStage(VK_SHADER_STAGE_FRAGMENT_BIT, SpvExecutionModelFragment)
  case Compute extends VulkanShaderStage(VK_SHADER_STAGE_COMPUTE_BIT, SpvExecutionModelGLCompute)
}
