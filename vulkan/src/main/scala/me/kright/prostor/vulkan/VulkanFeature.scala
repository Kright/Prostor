package me.kright.prostor.vulkan

import org.lwjgl.vulkan.EXTDebugUtils.VK_EXT_DEBUG_UTILS_EXTENSION_NAME
import org.lwjgl.vulkan.EXTHdrMetadata.VK_EXT_HDR_METADATA_EXTENSION_NAME
import org.lwjgl.vulkan.EXTMemoryBudget.VK_EXT_MEMORY_BUDGET_EXTENSION_NAME
import org.lwjgl.vulkan.KHRAccelerationStructure.VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME
import org.lwjgl.vulkan.KHRDeferredHostOperations.VK_KHR_DEFERRED_HOST_OPERATIONS_EXTENSION_NAME
import org.lwjgl.vulkan.KHRFragmentShaderBarycentric.VK_KHR_FRAGMENT_SHADER_BARYCENTRIC_EXTENSION_NAME
import org.lwjgl.vulkan.KHRRayQuery.VK_KHR_RAY_QUERY_EXTENSION_NAME
import org.lwjgl.vulkan.KHRSwapchain.VK_KHR_SWAPCHAIN_EXTENSION_NAME

import scala.collection.immutable.ArraySeq

/** What a device may lack; it is enabled where present, [[VulkanDevice.has]] tells.
 *
 * @param vulkanName for messages
 * @param bits       all of them are switched on
 * @param extensions of the device */
enum VulkanFeature(val vulkanName: String, val bits: ArraySeq[FeatureBit] = ArraySeq.empty, val extensions: ArraySeq[String] = ArraySeq.empty) derives CanEqual {
  case DrawIndirectFirstInstance extends VulkanFeature(FeatureBit(FeatureStruct.Core, "drawIndirectFirstInstance"))
  case DrawIndirectCount extends VulkanFeature(FeatureBit(FeatureStruct.Vulkan12, "drawIndirectCount"))
  case MultiDrawIndirect extends VulkanFeature(FeatureBit(FeatureStruct.Core, "multiDrawIndirect"))
  case DepthClamp extends VulkanFeature(FeatureBit(FeatureStruct.Core, "depthClamp"))
  /** [[VulkanBlend.PremultipliedByChannel]] */
  case DualSourceBlend extends VulkanFeature(FeatureBit(FeatureStruct.Core, "dualSrcBlend"))
  case TextureCompressionBc extends VulkanFeature(FeatureBit(FeatureStruct.Core, "textureCompressionBC"))
  case SamplerAnisotropy extends VulkanFeature(FeatureBit(FeatureStruct.Core, "samplerAnisotropy"))
  case PipelineStatistics extends VulkanFeature(FeatureBit(FeatureStruct.Core, "pipelineStatisticsQuery"))
  /** `Min` and `Max` of a depth that is resolved */
  case DepthResolveMinMax extends VulkanFeature("supportedDepthResolveModes of MIN and MAX")
  /** the times of the GPU; the queue must have them too */
  case Timestamps extends VulkanFeature("hostQueryReset with timestampValidBits", ArraySeq(FeatureBit(FeatureStruct.Vulkan12, "hostQueryReset")))
  /** of an instance made with the extensions of a surface */
  case Swapchain extends VulkanFeature(VK_KHR_SWAPCHAIN_EXTENSION_NAME, extensions = ArraySeq(VK_KHR_SWAPCHAIN_EXTENSION_NAME))
  /** a display hears how bright a picture may be */
  case HdrMetadata extends VulkanFeature(VK_EXT_HDR_METADATA_EXTENSION_NAME, extensions = ArraySeq(VK_EXT_HDR_METADATA_EXTENSION_NAME))
  case MemoryBudget extends VulkanFeature(VK_EXT_MEMORY_BUDGET_EXTENSION_NAME, extensions = ArraySeq(VK_EXT_MEMORY_BUDGET_EXTENSION_NAME))
  /** rays from any shader, and the [[VulkanStructure]]s they go through: one is of no use without the other */
  case RayQuery extends VulkanFeature("rayQuery with accelerationStructure",
    ArraySeq(FeatureBit(FeatureStruct.RayQuery, "rayQuery"), FeatureBit(FeatureStruct.AccelerationStructure, "accelerationStructure")),
    ArraySeq(VK_KHR_RAY_QUERY_EXTENSION_NAME, VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME, VK_KHR_DEFERRED_HOST_OPERATIONS_EXTENSION_NAME))
  /** where a pixel lies in its triangle, for a fragment shader */
  case Barycentrics extends VulkanFeature("fragmentShaderBarycentric", ArraySeq(FeatureBit(FeatureStruct.Barycentrics, "fragmentShaderBarycentric")),
    ArraySeq(VK_KHR_FRAGMENT_SHADER_BARYCENTRIC_EXTENSION_NAME))
  /** of the instance: names of objects and labels of commands */
  case DebugUtils extends VulkanFeature(VK_EXT_DEBUG_UTILS_EXTENSION_NAME)

  def this(bit: FeatureBit) = this(bit.name, ArraySeq(bit))
}
