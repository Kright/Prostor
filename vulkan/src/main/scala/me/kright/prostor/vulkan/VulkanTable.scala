package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.vulkan.struct.{GpuHandle, GpuHandleKind, SampledTexture}
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil.{memAllocLong, memFree}
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK11.vkGetPhysicalDeviceProperties2
import org.lwjgl.vulkan.VK12.*
import org.lwjgl.vulkan.VK13.VK_IMAGE_LAYOUT_READ_ONLY_OPTIMAL

import scala.util.Using

/** The one descriptor set and the one pipeline layout of all programs: textures, samplers and storage images by index, declared to a
 * shader by [[VulkanTable.glsl]]. Any thread. */
final class VulkanTable private[vulkan](device: VulkanDevice) extends AutoCloseable {
  /** of `textures`, of `arrays` and of `storages` */
  val size: Int = VulkanTable.sizeOn(device)

  private val slots = VulkanTableArray.values.map { array =>
    if (array == VulkanTableArray.Samplers) new VulkanTableSlots(array.name, VulkanTable.samplers, "always")
    else new VulkanTableSlots(array.name, size, s"the least of VulkanNeeds.textures, ${device.needs.textures}, and the limits of $device")
  }

  private val scope = new CloseableScope
  private val standIns = scope(new VulkanStandIns(using device))

  val setLayout: Long = makeSetLayout()
  scope.onClose(vkDestroyDescriptorSetLayout(device.vk, setLayout, null))

  /** with [[VulkanTable.pushBytes]] of push constants for [[VulkanTable.pushStages]] */
  val pipelineLayout: Long = scope.closeOnFailure(makePipelineLayout())
  scope.onClose(vkDestroyPipelineLayout(device.vk, pipelineLayout, null))

  val pool: Long = scope.closeOnFailure(makePool())
  scope.onClose(vkDestroyDescriptorPool(device.vk, pool, null))

  val set: Long = scope.closeOnFailure(allocateSet())
  private val sets = memAllocLong(1).put(0, set)
  scope.onClose(memFree(sets))

  /** Takes a slot. It is given back when `owner` is freed, so no list that may read it is alive then.
   *
   * @param handle a `VkImageView`, a `VkSampler` for [[GpuHandleKind.Sampler]]
   * @param owner  null for what lives as long as the device */
  def add[Kind <: GpuHandleKind & Singleton](kind: Kind, handle: Long, owner: VulkanResource | Null): GpuHandle[Kind] = {
    add(kind, owner, view = null)(handle)
  }

  /** a slot of [[VulkanImageView]] */
  private[vulkan] def add[Kind <: GpuHandleKind & Singleton](kind: Kind, view: VulkanImageView): GpuHandle[Kind] = {
    add(kind, view.image, view)(view.handleAs(isArray = kind == GpuHandleKind.TextureArray))
  }

  private def add[Kind <: GpuHandleKind & Singleton](kind: Kind, owner: VulkanResource | Null, view: VulkanImageView | Null)
                                                    (handle: => Long): GpuHandle[Kind] = synchronized {
    if (owner != null && owner.isClosed) throw new IllegalStateException(s"${owner.label} is closed and gets no slot in the table")
    val array = VulkanTableArray.of(kind)
    val standIn = if (owner == null) VK_NULL_HANDLE else standIns.of(array)
    val index = slots(array.ordinal).take(owner, view)
    if (owner != null) {
      val scope = owner.scope
      scope.onClose(free(array, index, standIn))
    }
    write(array, index, handle)
    GpuHandle(index)
  }

  /** why a shader must not use the slot; null if it may */
  def fault(kind: GpuHandleKind, index: Int): String | Null = slots(VulkanTableArray.of(kind).ordinal).fault(index)

  /** of an index without a [[fault]]; null for what is no view of a [[VulkanImage]] */
  private[vulkan] def viewAt(kind: GpuHandleKind, index: Int): VulkanImageView | Null = slots(VulkanTableArray.of(kind).ordinal).viewAt(index)

  /** @param bindPoint `VK_PIPELINE_BIND_POINT_…` */
  def bind(commands: VkCommandBuffer, bindPoint: Int): Unit = {
    vkCmdBindDescriptorSets(commands, bindPoint, pipelineLayout, 0, sets, null)
  }

  override def close(): Unit = scope.close()

  private def free(array: VulkanTableArray, index: Int, standIn: Long): Unit = synchronized {
    write(array, index, standIn)
    slots(array.ordinal).give(index)
  }

  private def write(array: VulkanTableArray, index: Int, handle: Long): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    val info = VkDescriptorImageInfo.calloc(1, stack)
    array match {
      case VulkanTableArray.Samplers => info.sampler(handle)
      case VulkanTableArray.Storages => info.imageView(handle).imageLayout(VK_IMAGE_LAYOUT_GENERAL)
      case VulkanTableArray.Textures | VulkanTableArray.Arrays => info.imageView(handle).imageLayout(VK_IMAGE_LAYOUT_READ_ONLY_OPTIMAL)
    }
    val writes = VkWriteDescriptorSet.calloc(1, stack).sType$Default()
      .dstSet(set)
      .dstBinding(array.binding)
      .dstArrayElement(index)
      .descriptorType(array.descriptorType)
      .descriptorCount(1)
      .pImageInfo(info)
    vkUpdateDescriptorSets(device.vk, writes, null)
  }

  private def makeSetLayout(): Long = VulkanCall.handle("vkCreateDescriptorSetLayout") { (stack, made) =>
    val bindings = VkDescriptorSetLayoutBinding.calloc(slots.length, stack)
    for (array <- VulkanTableArray.values) {
      bindings.get(array.ordinal)
        .binding(array.binding)
        .descriptorType(array.descriptorType)
        .descriptorCount(slots(array.ordinal).size)
        .stageFlags(VK_SHADER_STAGE_ALL)
    }
    // a slot is written while lists in flight read others, and most are never written
    val changing = VK_DESCRIPTOR_BINDING_PARTIALLY_BOUND_BIT | VK_DESCRIPTOR_BINDING_UPDATE_AFTER_BIND_BIT |
      VK_DESCRIPTOR_BINDING_UPDATE_UNUSED_WHILE_PENDING_BIT
    val flags = VkDescriptorSetLayoutBindingFlagsCreateInfo.calloc(stack).sType$Default()
      .bindingCount(slots.length)
      .pBindingFlags(stack.ints(slots.map(_ => changing)*))
    val info = VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default()
      .pNext(flags)
      .flags(VK_DESCRIPTOR_SET_LAYOUT_CREATE_UPDATE_AFTER_BIND_POOL_BIT)
      .pBindings(bindings)
    vkCreateDescriptorSetLayout(device.vk, info, null, made)
  }

  private def makePipelineLayout(): Long = VulkanCall.handle("vkCreatePipelineLayout") { (stack, made) =>
    val range = VkPushConstantRange.calloc(1, stack).stageFlags(VulkanTable.pushStages).size(VulkanTable.pushBytes)
    val info = VkPipelineLayoutCreateInfo.calloc(stack).sType$Default().pSetLayouts(stack.longs(setLayout)).pPushConstantRanges(range)
    vkCreatePipelineLayout(device.vk, info, null, made)
  }

  private def makePool(): Long = VulkanCall.handle("vkCreateDescriptorPool") { (stack, made) =>
    val sizes = VkDescriptorPoolSize.calloc(slots.length, stack)
    for (array <- VulkanTableArray.values) {
      sizes.get(array.ordinal).`type`(array.descriptorType).descriptorCount(slots(array.ordinal).size)
    }
    val info = VkDescriptorPoolCreateInfo.calloc(stack).sType$Default()
      .flags(VK_DESCRIPTOR_POOL_CREATE_UPDATE_AFTER_BIND_BIT)
      .maxSets(1)
      .pPoolSizes(sizes)
    vkCreateDescriptorPool(device.vk, info, null, made)
  }

  private def allocateSet(): Long = VulkanCall.handle("vkAllocateDescriptorSets") { (stack, made) =>
    val info = VkDescriptorSetAllocateInfo.calloc(stack).sType$Default().descriptorPool(pool).pSetLayouts(stack.longs(setLayout))
    vkAllocateDescriptorSets(device.vk, info, made)
  }
}


object VulkanTable {
  /** what every device has */
  inline val pushBytes = 128
  inline val pushStages = VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT | VK_SHADER_STAGE_COMPUTE_BIT

  private inline val samplers = 256

  /** the declarations for a shader: `texture(sampler2D(textures[push.picture], samplers[push.linear]), uv)`; an index that differs
   * inside a draw or a dispatch goes in `nonuniformEXT()` */
  val glsl: String =
    """#extension GL_EXT_nonuniform_qualifier : require
      |layout(set = 0, binding = 0) uniform texture2D textures[];
      |layout(set = 0, binding = 1) uniform texture2DArray arrays[];
      |layout(set = 0, binding = 2) uniform sampler samplers[];
      |layout(set = 0, binding = 2) uniform samplerShadow shadowSamplers[];
      |layout(set = 0, binding = 3) uniform writeonly image2D storages[];
      |""".stripMargin

  private def sizeOn(device: VulkanDevice): Int = Using.resource(MemoryStack.stackPush()) { stack =>
    val limits = VkPhysicalDeviceVulkan12Properties.calloc(stack).sType$Default()
    vkGetPhysicalDeviceProperties2(device.physical.vk, VkPhysicalDeviceProperties2.calloc(stack).sType$Default().pNext(limits))
    val sampled = least(limits.maxPerStageDescriptorUpdateAfterBindSampledImages(), limits.maxDescriptorSetUpdateAfterBindSampledImages())
    val storage = least(limits.maxPerStageDescriptorUpdateAfterBindStorageImages(), limits.maxDescriptorSetUpdateAfterBindStorageImages())
    val all = least(limits.maxPerStageUpdateAfterBindResources(), limits.maxUpdateAfterBindDescriptorsInAllPools())
    Seq(device.needs.textures.toLong, sampled / 2, storage, (all - samplers) / 3, 1L << SampledTexture.textureBits).min.toInt
  }

  /** a limit may have all of its 32 bits set */
  private def least(a: Int, b: Int): Long = Math.min(Integer.toUnsignedLong(a), Integer.toUnsignedLong(b))
}
