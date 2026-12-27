package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.struct.{GpuHandleKind, GpuSampler}
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.{VkPhysicalDeviceProperties, VkSamplerCreateInfo}

import scala.collection.mutable
import scala.util.Using

/** Samplers of the table: one for infos that are equal on this device, until the device closes. Any thread. */
final class VulkanSamplers private[vulkan](device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val made = mutable.HashMap[VulkanSamplerInfo, (index: GpuSampler, handle: Long)]()

  val maxAnisotropy: Float = {
    if (!device.has(VulkanFeature.SamplerAnisotropy)) 1f
    else Using.resource(MemoryStack.stackPush()) { stack =>
      val properties = VkPhysicalDeviceProperties.calloc(stack)
      vkGetPhysicalDeviceProperties(device.physical.vk, properties)
      properties.limits().maxSamplerAnisotropy()
    }
  }

  /** its place in `samplers` of the table */
  def apply(info: VulkanSamplerInfo): GpuSampler = of(info).index

  /** `VkSampler` of the same one, for a descriptor set of one's own */
  def handleOf(info: VulkanSamplerInfo): Long = of(info).handle

  private def of(info: VulkanSamplerInfo): (index: GpuSampler, handle: Long) = synchronized {
    device.lifetimes.requireOpen()
    val possible = info.copy(anisotropy = Math.min(info.anisotropy, maxAnisotropy))
    made.getOrElseUpdate(possible, make(possible))
  }

  override def close(): Unit = scope.close()

  private def make(info: VulkanSamplerInfo): (index: GpuSampler, handle: Long) = {
    val handle = VulkanCall.handle("vkCreateSampler") { (stack, made) =>
      val texels = if (info.filter == VulkanFilter.Nearest) VK_FILTER_NEAREST else VK_FILTER_LINEAR
      val isTrilinear = info.filter == VulkanFilter.Trilinear
      val compare = info.compare
      val create = VkSamplerCreateInfo.calloc(stack).sType$Default()
        .magFilter(texels)
        .minFilter(texels)
        .mipmapMode(if (isTrilinear) VK_SAMPLER_MIPMAP_MODE_LINEAR else VK_SAMPLER_MIPMAP_MODE_NEAREST)
        // the first level alone is what a LOD under a half rounds to; at 0 the filter would always be that of magnification
        .maxLod(if (isTrilinear) VK_LOD_CLAMP_NONE else 0.25f)
        .addressModeU(info.wrapU.vk)
        .addressModeV(info.wrapV.vk)
        .addressModeW(VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE)
        .anisotropyEnable(info.anisotropy > 1f)
        .maxAnisotropy(info.anisotropy)
      if (compare != null) create.compareEnable(true).compareOp(compare.vk)
      vkCreateSampler(device.vk, create, null, made)
    }
    scope.onClose(vkDestroySampler(device.vk, handle, null))
    device.names.set(VK_OBJECT_TYPE_SAMPLER, handle, info.toString)
    (index = device.table.add(GpuHandleKind.Sampler, handle, owner = null), handle = handle)
  }
}
