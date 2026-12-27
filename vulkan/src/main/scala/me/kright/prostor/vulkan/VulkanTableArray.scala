package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.GpuHandleKind
import org.lwjgl.vulkan.VK10.*

/** One array of the table, a binding of its set.
 *
 * @param glsl the element a shader declares there */
private[vulkan] enum VulkanTableArray(val kind: GpuHandleKind, val binding: Int, val name: String, val glsl: String, val descriptorType: Int) derives CanEqual {
  case Textures extends VulkanTableArray(GpuHandleKind.Texture, 0, "textures", "texture2D", VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE)
  case Arrays extends VulkanTableArray(GpuHandleKind.TextureArray, 1, "arrays", "texture2DArray", VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE)
  case Samplers extends VulkanTableArray(GpuHandleKind.Sampler, 2, "samplers", "sampler", VK_DESCRIPTOR_TYPE_SAMPLER)
  case Storages extends VulkanTableArray(GpuHandleKind.StorageImage, 3, "storages", "image2D", VK_DESCRIPTOR_TYPE_STORAGE_IMAGE)
}


private[vulkan] object VulkanTableArray {
  private val byKind = GpuHandleKind.values.map(kind => VulkanTableArray.values.find(_.kind == kind).get)

  def of(kind: GpuHandleKind): VulkanTableArray = byKind(kind.ordinal)
}
