package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.{VkComputePipelineCreateInfo, VkShaderModuleCreateInfo}

import scala.collection.immutable.ArraySeq

/** What a [[VulkanProgram]] holds of its stages, until it is given others. */
private[vulkan] final class VulkanProgramParts(label: String, val stages: ArraySeq[VulkanSpirv])(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val isCompute: Boolean = stages.map(_.stage) == ArraySeq(VulkanShaderStage.Compute)
  require(isCompute || VulkanProgramParts.drawing.contains(stages.map(_.stage)),
    s"$label: a program is Compute, or Vertex and Fragment, or Vertex alone, not ${stages.map(_.stage).mkString(", ")}")

  val reflections: ArraySeq[VulkanReflection] = stages.map(new VulkanReflection(label, _))
  val takesPush: Boolean = reflections.exists(_.takesPush)
  val modules: ArraySeq[Long] = stages.map(makeModule)
  val computePipeline: Long = if (isCompute) makeComputePipeline() else VK_NULL_HANDLE

  /** those a push has been compared with; replaced and never changed, for other threads read it */
  @volatile var pushTypes: Array[VulkanPushType] = Array.empty

  def ownPipeline(handle: Long): Unit = {
    scope.onClose(vkDestroyPipeline(device.vk, handle, null))
    device.names.set(VK_OBJECT_TYPE_PIPELINE, handle, label)
  }

  override def close(): Unit = scope.close()

  private def makeModule(spirv: VulkanSpirv): Long = scope.closeOnFailure {
    val handle = VulkanCall.handle(s"$label: ${spirv.name}: vkCreateShaderModule") { (stack, made) =>
      vkCreateShaderModule(device.vk, VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(spirv.words.asByteBuffer()), null, made)
    }
    scope.onClose(vkDestroyShaderModule(device.vk, handle, null))
    device.names.set(VK_OBJECT_TYPE_SHADER_MODULE, handle, s"$label/${spirv.name}")
    handle
  }

  private def makeComputePipeline(): Long = scope.closeOnFailure {
    val handle = VulkanCall.handle(s"$label: vkCreateComputePipelines") { (stack, made) =>
      val info = VkComputePipelineCreateInfo.calloc(1, stack).sType$Default().layout(device.table.pipelineLayout)
      info.stage().sType$Default().stage(VK_SHADER_STAGE_COMPUTE_BIT).module(modules.head).pName(stack.UTF8("main"))
      vkCreateComputePipelines(device.vk, device.pipelineCache.handleForOne(), info, null, made)
    }
    ownPipeline(handle)
    handle
  }
}


private object VulkanProgramParts {
  private val drawing = Set(ArraySeq(VulkanShaderStage.Vertex, VulkanShaderStage.Fragment), ArraySeq(VulkanShaderStage.Vertex))
}
