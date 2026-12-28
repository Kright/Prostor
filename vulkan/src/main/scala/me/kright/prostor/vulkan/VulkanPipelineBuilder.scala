package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*

/** Makes the `VkPipeline` of a program that draws. Vertices are pulled, so there is no input of them; the viewport and the scissor are set by
 * the pass. */
private[vulkan] final class VulkanPipelineBuilder(program: VulkanProgram, state: VulkanPipelineState, targets: VulkanTargetFormats) {
  private val device = program.device
  private val label = program.label

  def make(): Long = {
    requireDrawable()
    VulkanCall.handle(s"$label: vkCreateGraphicsPipelines") { (stack, made) =>
      val info = VkGraphicsPipelineCreateInfo.calloc(1, stack).sType$Default()
        .pNext(renderingOf(stack))
        .pStages(stagesOf(stack))
        .pVertexInputState(VkPipelineVertexInputStateCreateInfo.calloc(stack).sType$Default())
        .pInputAssemblyState(VkPipelineInputAssemblyStateCreateInfo.calloc(stack).sType$Default().topology(VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST))
        .pViewportState(VkPipelineViewportStateCreateInfo.calloc(stack).sType$Default().viewportCount(1).scissorCount(1))
        .pRasterizationState(rasterizationOf(stack))
        .pMultisampleState(VkPipelineMultisampleStateCreateInfo.calloc(stack).sType$Default().rasterizationSamples(targets.samples))
        .pDepthStencilState(depthOf(stack))
        .pColorBlendState(blendingOf(stack))
        .pDynamicState(VkPipelineDynamicStateCreateInfo.calloc(stack).sType$Default()
          .pDynamicStates(stack.ints(VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR)))
        .layout(device.table.pipelineLayout)
      vkCreateGraphicsPipelines(device.vk, device.pipelineCache.handleForOne(), info, null, made)
    }
  }

  private def requireDrawable(): Unit = {
    require(!program.isCompute, s"$label is ${program.shape}, it computes and has no pipeline to draw with")
    require(targets.colors.isEmpty || program.stages.length == 2,
      s"$label is ${program.shape}, without a fragment shader, and is to draw colour: $targets")
    targets.requireOn(device.physical, label)
    if (state.blend.hasTwoOutputs) device.requireHas(VulkanFeature.DualSourceBlend, label)
    if (program.stages.length == 2) program.requireColors(targets.colors, state.blend)
    if (state.depthClamp) device.requireHas(VulkanFeature.DepthClamp, label)
    if (state.blend != VulkanBlend.Opaque) for (format <- targets.colors) {
      if ((format.featuresOn(device.physical) & VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BLEND_BIT) == 0) {
        throw new VulkanException(s"$label: $device does not blend into images of $format")
      }
    }
  }

  private def renderingOf(stack: MemoryStack): VkPipelineRenderingCreateInfo = {
    val depth = targets.depth
    VkPipelineRenderingCreateInfo.calloc(stack).sType$Default()
      .viewMask(VulkanRendering.viewMaskOf(targets.layers))
      .colorAttachmentCount(targets.colors.length)
      .pColorAttachmentFormats(stack.ints(targets.colors.map(_.vk)*))
      .depthAttachmentFormat(if (depth == null) VK_FORMAT_UNDEFINED else depth.vk)
  }

  private def stagesOf(stack: MemoryStack): VkPipelineShaderStageCreateInfo.Buffer = {
    val stages = VkPipelineShaderStageCreateInfo.calloc(program.stages.length, stack)
    for (i <- program.stages.indices) {
      stages.get(i).sType$Default().stage(program.stages(i).stage.vk).module(program.modules(i)).pName(stack.UTF8("main"))
    }
    if (targets.colors.nonEmpty) stages.get(1).pSpecializationInfo(colorFormatOf(stack))
    stages
  }

  /** a shader without the constant does not mind it */
  private def colorFormatOf(stack: MemoryStack): VkSpecializationInfo = {
    val entries = VkSpecializationMapEntry.calloc(1, stack)
    entries.get(0).constantID(VulkanTargetFormats.colorFormatConstant).offset(0).size(Integer.BYTES)
    val format = stack.malloc(Integer.BYTES)
    format.putInt(0, targets.colors(0).vk)
    VkSpecializationInfo.calloc(stack).pMapEntries(entries).pData(format)
  }

  private def rasterizationOf(stack: MemoryStack): VkPipelineRasterizationStateCreateInfo = {
    VkPipelineRasterizationStateCreateInfo.calloc(stack).sType$Default()
      .depthClampEnable(state.depthClamp)
      .depthBiasEnable(state.depthBias != VulkanDepthBias.none)
      .depthBiasConstantFactor(state.depthBias.steps)
      .depthBiasSlopeFactor(state.depthBias.pixels)
      .polygonMode(VK_POLYGON_MODE_FILL)
      .cullMode(state.cull.vk)
      .frontFace(VK_FRONT_FACE_COUNTER_CLOCKWISE)
      .lineWidth(1f)
  }

  private def depthOf(stack: MemoryStack): VkPipelineDepthStencilStateCreateInfo = {
    VkPipelineDepthStencilStateCreateInfo.calloc(stack).sType$Default()
      .depthTestEnable(targets.depth != null)
      .depthWriteEnable(targets.depth != null && state.depthWrite)
      .depthCompareOp(state.depthCompare.vk)
  }

  private def blendingOf(stack: MemoryStack): VkPipelineColorBlendStateCreateInfo = {
    val ofTargets = VkPipelineColorBlendAttachmentState.calloc(targets.colors.length, stack)
    ofTargets.forEach { target =>
      target
        .blendEnable(state.blend != VulkanBlend.Opaque)
        .srcColorBlendFactor(state.blend.source)
        .dstColorBlendFactor(state.blend.destination)
        .colorBlendOp(VK_BLEND_OP_ADD)
        .srcAlphaBlendFactor(VK_BLEND_FACTOR_ONE)
        .dstAlphaBlendFactor(state.blend.destination)
        .alphaBlendOp(VK_BLEND_OP_ADD)
        .colorWriteMask(VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT | VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT)
    }
    VkPipelineColorBlendStateCreateInfo.calloc(stack).sType$Default().pAttachments(ofTargets)
  }
}
