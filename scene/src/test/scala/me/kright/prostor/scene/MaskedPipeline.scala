package me.kright.prostor.scene

import me.kright.prostor.vulkan.*
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*

/** A pipeline of the scene that draws into some samples of a pixel alone, by the state and not by the shader: the way B of the DESIGN.md of
 * the scene. Its state is that of `of`, and of what it blends nothing is needed. */
final class MaskedPipeline(of: VulkanPipeline, mask: Int)(using device: VulkanDevice) extends AutoCloseable {
  val handle: Long = make()

  override def close(): Unit = vkDestroyPipeline(device.vk, handle, null)

  private def make(): Long = VulkanCall.handle("vkCreateGraphicsPipelines of a mask") { (stack, made) =>
    val program = of.program
    val targets = of.targets
    val stages = VkPipelineShaderStageCreateInfo.calloc(program.stages.length, stack)
    for (i <- program.stages.indices) {
      stages.get(i).sType$Default().stage(program.stages(i).stage.vk).module(program.modules(i)).pName(stack.UTF8("main"))
    }
    val blending = VkPipelineColorBlendAttachmentState.calloc(targets.colors.length, stack)
    blending.forEach(_.colorWriteMask(0xf))
    val depth = targets.depth
    val info = VkGraphicsPipelineCreateInfo.calloc(1, stack).sType$Default()
      .pNext(VkPipelineRenderingCreateInfo.calloc(stack).sType$Default()
        .colorAttachmentCount(targets.colors.length)
        .pColorAttachmentFormats(stack.ints(targets.colors.map(_.vk)*))
        .depthAttachmentFormat(if (depth == null) VK_FORMAT_UNDEFINED else depth.vk))
      .pStages(stages)
      .pVertexInputState(VkPipelineVertexInputStateCreateInfo.calloc(stack).sType$Default())
      .pInputAssemblyState(VkPipelineInputAssemblyStateCreateInfo.calloc(stack).sType$Default().topology(VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST))
      .pViewportState(VkPipelineViewportStateCreateInfo.calloc(stack).sType$Default().viewportCount(1).scissorCount(1))
      .pRasterizationState(VkPipelineRasterizationStateCreateInfo.calloc(stack).sType$Default()
        .cullMode(of.state.cull.vk).frontFace(VK_FRONT_FACE_COUNTER_CLOCKWISE).lineWidth(1f))
      .pMultisampleState(VkPipelineMultisampleStateCreateInfo.calloc(stack).sType$Default()
        .rasterizationSamples(targets.samples).pSampleMask(stack.ints(mask)))
      .pDepthStencilState(VkPipelineDepthStencilStateCreateInfo.calloc(stack).sType$Default()
        .depthTestEnable(true).depthWriteEnable(of.state.depthWrite).depthCompareOp(of.state.depthCompare.vk))
      .pColorBlendState(VkPipelineColorBlendStateCreateInfo.calloc(stack).sType$Default().pAttachments(blending))
      .pDynamicState(VkPipelineDynamicStateCreateInfo.calloc(stack).sType$Default()
        .pDynamicStates(stack.ints(VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR)))
      .layout(device.table.pipelineLayout)
    vkCreateGraphicsPipelines(device.vk, VK_NULL_HANDLE, info, null, made)
  }
}
