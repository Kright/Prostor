package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.SpirvStructs
import org.lwjgl.system.{MemoryStack, MemoryUtil}
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK13.VK_IMAGE_LAYOUT_READ_ONLY_OPTIMAL

import scala.util.Using

/** Uses one buffer or view by a dispatch of its own Vulkan calls. What it uses is in a descriptor of its own, neither in an array nor
 * behind an address, so the validation layer sees the layout and the barriers around it.
 *
 * @param descriptorType `VK_DESCRIPTOR_TYPE_…`
 * @param use            GLSL: the declaration of the binding, then the statement */
final class VulkanProbe private(label: String, descriptorType: Int, use: (declared: String, done: String))(describe: VkWriteDescriptorSet => Any)
                               (using VulkanDevice) extends VulkanTestResource(label) {
  private val setLayout = VulkanCall.handle("vkCreateDescriptorSetLayout") { (stack, made) =>
    val binding = VkDescriptorSetLayoutBinding.calloc(1, stack)
      .descriptorType(descriptorType)
      .descriptorCount(1)
      .stageFlags(VK_SHADER_STAGE_COMPUTE_BIT)
    vkCreateDescriptorSetLayout(device.vk, VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().pBindings(binding), null, made)
  }
  scope.onClose(vkDestroyDescriptorSetLayout(device.vk, setLayout, null))

  private val layout = VulkanCall.handle("vkCreatePipelineLayout") { (stack, made) =>
    vkCreatePipelineLayout(device.vk, VkPipelineLayoutCreateInfo.calloc(stack).sType$Default().pSetLayouts(stack.longs(setLayout)), null, made)
  }
  scope.onClose(vkDestroyPipelineLayout(device.vk, layout, null))

  private val module = VulkanCall.handle("vkCreateShaderModule") { (stack, made) =>
    val code = Using.resource(new SpirvStructs)(_.compile(
      s"""#version 460
         |#extension GL_EXT_samplerless_texture_functions : require
         |layout(local_size_x = 1) in;
         |layout(set = 0, binding = 0) ${use.declared};
         |shared vec4 seen;
         |void main() { ${use.done}; }
         |""".stripMargin))
    vkCreateShaderModule(device.vk, VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(MemoryUtil.memByteBuffer(code)), null, made)
  }
  scope.onClose(vkDestroyShaderModule(device.vk, module, null))

  private val pipeline = VulkanCall.handle("vkCreateComputePipelines") { (stack, made) =>
    val create = VkComputePipelineCreateInfo.calloc(1, stack).sType$Default().layout(layout)
    create.stage().sType$Default().stage(VK_SHADER_STAGE_COMPUTE_BIT).module(module).pName(stack.UTF8("main"))
    vkCreateComputePipelines(device.vk, VK_NULL_HANDLE, create, null, made)
  }
  scope.onClose(vkDestroyPipeline(device.vk, pipeline, null))

  private val pool = VulkanCall.handle("vkCreateDescriptorPool") { (stack, made) =>
    val size = VkDescriptorPoolSize.calloc(1, stack).`type`(descriptorType).descriptorCount(1)
    vkCreateDescriptorPool(device.vk, VkDescriptorPoolCreateInfo.calloc(stack).sType$Default().maxSets(1).pPoolSizes(size), null, made)
  }
  scope.onClose(vkDestroyDescriptorPool(device.vk, pool, null))

  private val set = VulkanCall.handle("vkAllocateDescriptorSets") { (stack, made) =>
    val info = VkDescriptorSetAllocateInfo.calloc(stack).sType$Default().descriptorPool(pool).pSetLayouts(stack.longs(setLayout))
    vkAllocateDescriptorSets(device.vk, info, made)
  }
  Using.resource(MemoryStack.stackPush()) { stack =>
    val write = VkWriteDescriptorSet.calloc(1, stack).sType$Default()
      .dstSet(set)
      .descriptorCount(1)
      .descriptorType(descriptorType)
    describe(write.get(0))
    vkUpdateDescriptorSets(device.vk, write, null)
  }
  made()

  def run(list: VulkanCommandList): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    vkCmdBindPipeline(list.vk, VK_PIPELINE_BIND_POINT_COMPUTE, pipeline)
    vkCmdBindDescriptorSets(list.vk, VK_PIPELINE_BIND_POINT_COMPUTE, layout, 0, stack.longs(set), null)
    vkCmdDispatch(list.vk, 1, 1, 1)
  }
}


object VulkanProbe {
  def samples(view: VulkanImageView)(using VulkanDevice): VulkanProbe = {
    ofImage("samples", view, VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE, VK_IMAGE_LAYOUT_READ_ONLY_OPTIMAL,
      (declared = "uniform texture2D picture", done = "seen = texelFetch(picture, ivec2(0), 0)"))
  }

  /** writes the first texel */
  def stores(view: VulkanImageView)(using VulkanDevice): VulkanProbe = {
    ofImage("stores", view, VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, VK_IMAGE_LAYOUT_GENERAL,
      (declared = "uniform writeonly image2D picture", done = "imageStore(picture, ivec2(0), vec4(1.0))"))
  }

  def reads(buffer: VulkanBuffer[?])(using VulkanDevice): VulkanProbe = {
    ofBuffer("reads", buffer, (declared = "readonly buffer Numbers { int numbers[]; }", done = "seen = vec4(numbers[0])"))
  }

  /** writes the first number */
  def writes(buffer: VulkanBuffer[?])(using VulkanDevice): VulkanProbe = {
    ofBuffer("writes", buffer, (declared = "buffer Numbers { int numbers[]; }", done = "numbers[0] = 77"))
  }

  private def ofImage(name: String, view: VulkanImageView, descriptorType: Int, layout: Int, use: (declared: String, done: String))
                     (using VulkanDevice): VulkanProbe = Using.resource(MemoryStack.stackPush()) { stack =>
    val info = VkDescriptorImageInfo.calloc(1, stack).imageView(view.handle).imageLayout(layout)
    new VulkanProbe(s"probe/$name", descriptorType, use)(_.pImageInfo(info))
  }

  private def ofBuffer(name: String, buffer: VulkanBuffer[?], use: (declared: String, done: String))
                      (using VulkanDevice): VulkanProbe = Using.resource(MemoryStack.stackPush()) { stack =>
    val info = VkDescriptorBufferInfo.calloc(1, stack).buffer(buffer.handle).range(VK_WHOLE_SIZE)
    new VulkanProbe(s"probe/$name", VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, use)(_.pBufferInfo(info))
  }
}
