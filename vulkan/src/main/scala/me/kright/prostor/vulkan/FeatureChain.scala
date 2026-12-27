package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil.{memGetInt, memPutInt}
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.VK_TRUE

/** The features of a device in one `pNext` chain: to be filled by the device, or by [[enable]] for a device to be made. A device that
 * does not know a struct leaves it as it is, so what is in it is lacking. */
final class FeatureChain(stack: MemoryStack) {
  private val rayQuery = VkPhysicalDeviceRayQueryFeaturesKHR.calloc(stack).sType$Default()
  private val accelerationStructure = VkPhysicalDeviceAccelerationStructureFeaturesKHR.calloc(stack).sType$Default().pNext(rayQuery.address())
  private val barycentrics = VkPhysicalDeviceFragmentShaderBarycentricFeaturesKHR.calloc(stack).sType$Default()
  private val vulkan13 = VkPhysicalDeviceVulkan13Features.calloc(stack).sType$Default()
  private val vulkan12 = VkPhysicalDeviceVulkan12Features.calloc(stack).sType$Default().pNext(vulkan13.address())
  private val vulkan11 = VkPhysicalDeviceVulkan11Features.calloc(stack).sType$Default().pNext(vulkan12.address())

  private var hasRays = false
  private var hasBarycentrics = false

  val head: VkPhysicalDeviceFeatures2 = VkPhysicalDeviceFeatures2.calloc(stack).sType$Default().pNext(vulkan11.address())

  def has(bit: FeatureBit): Boolean = memGetInt(addressOf(bit)) != 0

  def enable(bit: FeatureBit): Unit = {
    bit.struct match {
      case FeatureStruct.RayQuery | FeatureStruct.AccelerationStructure => addRays()
      case FeatureStruct.Barycentrics => addBarycentrics()
      case _ => ()
    }
    memPutInt(addressOf(bit), VK_TRUE)
  }

  /** the structs of [[VulkanFeature.RayQuery]], which only a device with its extensions may be asked about */
  def addRays(): Unit = if (!hasRays) {
    hasRays = true
    rayQuery.pNext(vulkan13.pNext())
    vulkan13.pNext(accelerationStructure.address())
  }

  /** the same of [[VulkanFeature.Barycentrics]] */
  def addBarycentrics(): Unit = if (!hasBarycentrics) {
    hasBarycentrics = true
    barycentrics.pNext(vulkan13.pNext())
    vulkan13.pNext(barycentrics.address())
  }

  /** all that a device made for this wrapper has: [[VulkanNeeds.always]] and these */
  def enableNeeds(optional: Set[VulkanFeature]): Unit = {
    VulkanNeeds.always.foreach(need => enable(need.bit))
    optional.flatMap(_.bits).foreach(enable)
  }

  private def addressOf(bit: FeatureBit): Long = {
    val struct = bit.struct match {
      case FeatureStruct.Core => head.features().address()
      case FeatureStruct.Vulkan11 => vulkan11.address()
      case FeatureStruct.Vulkan12 => vulkan12.address()
      case FeatureStruct.Vulkan13 => vulkan13.address()
      case FeatureStruct.AccelerationStructure => accelerationStructure.address()
      case FeatureStruct.RayQuery => rayQuery.address()
      case FeatureStruct.Barycentrics => barycentrics.address()
    }
    struct + bit.offset
  }
}
