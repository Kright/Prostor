package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.IVec3
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.KHRSurface.VK_KHR_SURFACE_EXTENSION_NAME
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK11.{vkGetPhysicalDeviceFeatures2, vkGetPhysicalDeviceProperties2}
import org.lwjgl.vulkan.VK12.{VK_RESOLVE_MODE_MAX_BIT, VK_RESOLVE_MODE_MIN_BIT}

import java.nio.ByteBuffer
import java.util.UUID
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** what a card can, asked once */
final class VulkanPhysicalDevice(val instance: VulkanInstance, val vk: VkPhysicalDevice) {
  /** those for graphics and compute, with the bits of their timestamps */
  val queueFamilies: ArraySeq[(index: Int, timestampBits: Int)] = findQueueFamilies()

  /** the first of [[queueFamilies]]; null if there is none */
  val queueFamily: (index: Int, timestampBits: Int) | Null = queueFamilies.headOption.orNull

  val extensions: Set[String] = {
    VulkanCall.list("vkEnumerateDeviceExtensionProperties", VkExtensionProperties.malloc(_)) { (count, properties) =>
      vkEnumerateDeviceExtensionProperties(vk, null: CharSequence | Null, count, properties)
    }((properties, i) => properties.get(i).extensionNameString()).toSet
  }

  /** without them Vulkan is not asked about rays */
  private val hasRayExtensions = VulkanFeature.RayQuery.extensions.forall(extensions.contains)

  /** @param uuid tells two equal cards apart, the same at the next start
   *  @param driver with its version
   *  @param patienceNs of a wait that is given no other: past it a card hangs, and a processor, llvmpipe, may be busy with other programs
   *  @param timestampPeriodNs of one tick of the timestamps
   *  @param maxPassColors     of one pass, 4 at least
   *  @param maxPassLayers     drawn at once by multiview, 6 at least
   *  @param passSamples       the bits of the numbers of samples a pass may have
   *  @param maxDispatch       groups of one dispatch, 65 535 each way at least
   *  @param maxIndirectDraws  of one call, 65 535 at least with [[VulkanFeature.MultiDrawIndirect]]
   *  @param pixelSteps        corners of triangles are moved to a grid of so many steps a pixel, 16 at least
   *  @param scratchAlignment  of the memory a [[VulkanStructure]] is built in, 1 without [[VulkanFeature.RayQuery]] */
  val (name: String, uuid: UUID, discrete: Boolean, driver: String, patienceNs: Long, resolvesDepthMinMax: Boolean, timestampPeriodNs: Float,
    maxPassColors: Int, maxPassLayers: Int, passSamples: Int, maxDispatch: IVec3, maxIndirectDraws: Int, pixelSteps: Int, scratchAlignment: Int) = Using.resource(MemoryStack.stackPush()) { stack =>
    val ofStructures = VkPhysicalDeviceAccelerationStructurePropertiesKHR.calloc(stack).sType$Default()
    val of12 = VkPhysicalDeviceVulkan12Properties.calloc(stack).sType$Default()
    if (hasRayExtensions) of12.pNext(ofStructures.address())
    val of11 = VkPhysicalDeviceVulkan11Properties.calloc(stack).sType$Default().pNext(of12.address())
    val all = VkPhysicalDeviceProperties2.calloc(stack).sType$Default().pNext(of11.address())
    vkGetPhysicalDeviceProperties2(vk, all)

    val uuidBytes = of11.deviceUUID().order(java.nio.ByteOrder.BIG_ENDIAN)
    val minMax = VK_RESOLVE_MODE_MIN_BIT | VK_RESOLVE_MODE_MAX_BIT
    val limits = all.properties().limits()
    val groups = limits.maxComputeWorkGroupCount()
    (all.properties().deviceNameString(),
      new UUID(uuidBytes.getLong(0), uuidBytes.getLong(8)),
      all.properties().deviceType() == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU,
      s"${of12.driverNameString()} ${of12.driverInfoString()}",
      if (all.properties().deviceType() == VK_PHYSICAL_DEVICE_TYPE_CPU) 60_000_000_000L else 10_000_000_000L,
      (of12.supportedDepthResolveModes() & minMax) == minMax,
      limits.timestampPeriod(),
      limits.maxColorAttachments(),
      of11.maxMultiviewViewCount(),
      limits.framebufferColorSampleCounts() & limits.framebufferDepthSampleCounts(),
      IVec3(VulkanPhysicalDevice.asInt(groups.get(0)), VulkanPhysicalDevice.asInt(groups.get(1)), VulkanPhysicalDevice.asInt(groups.get(2))),
      VulkanPhysicalDevice.asInt(limits.maxDrawIndirectCount()),
      1 << limits.subPixelPrecisionBits(),
      Math.max(1, ofStructures.minAccelerationStructureScratchOffsetAlignment()))
  }

  /** @param features     the optional ones that are present
   *  @param lackingAlways lines about [[VulkanNeeds.always]] */
  val (features: Set[VulkanFeature], lackingAlways: ArraySeq[String]) = Using.resource(MemoryStack.stackPush()) { stack =>
    val chain = new FeatureChain(stack)
    if (hasRayExtensions) chain.addRays()
    if (VulkanFeature.Barycentrics.extensions.forall(extensions.contains)) chain.addBarycentrics()
    vkGetPhysicalDeviceFeatures2(vk, chain.head)
    (VulkanFeature.values.filter(isPresent(_, chain)).toSet,
      VulkanNeeds.always.filterNot(need => chain.has(need.bit)).map(VulkanNeeds.lacking))
  }

  /** a line for each thing the device lacks; empty for a device that will do */
  def missing(needs: VulkanNeeds): ArraySeq[String] = missing(needs, features, extensions)

  /** [[missing]] on a device made of this one with these alone switched on */
  private[vulkan] def missing(needs: VulkanNeeds, features: Set[VulkanFeature], extensions: Set[String]): ArraySeq[String] = {
    Option.when(queueFamily == null)("no queue for graphics and compute").to(ArraySeq) ++
      lackingAlways ++
      needs.features.filterNot(features.contains).map(feature => s"no `${feature.vulkanName}`, the program needs VulkanFeature.$feature") ++
      needs.extensions.filterNot(extensions.contains).map(extension => s"no `$extension`, the program needs this extension")
  }

  override def toString: String = name

  private def isPresent(feature: VulkanFeature, chain: FeatureChain): Boolean = {
    feature.bits.forall(chain.has) && feature.extensions.forall(extensions.contains) && (feature match {
      case VulkanFeature.Timestamps => queueFamilies.forall(_.timestampBits > 0)
      case VulkanFeature.DepthResolveMinMax => resolvesDepthMinMax
      case VulkanFeature.Swapchain | VulkanFeature.HdrMetadata => instance.extensions.contains(VK_KHR_SURFACE_EXTENSION_NAME)
      case VulkanFeature.DebugUtils => instance.hasDebugUtils
      // Mesa 25.2: a draw without a count takes that of the counted draw before it in the list
      case VulkanFeature.DrawIndirectCount => !driver.startsWith("llvmpipe")
      case _ => true
    })
  }

  private def findQueueFamilies(): ArraySeq[(index: Int, timestampBits: Int)] = {
    val families = VulkanCall.list("vkGetPhysicalDeviceQueueFamilyProperties", VkQueueFamilyProperties.malloc(_)) { (count, properties) =>
      vkGetPhysicalDeviceQueueFamilyProperties(vk, count, properties)
      VK_SUCCESS
    }((properties, i) => (index = i, flags = properties.get(i).queueFlags(), timestampBits = properties.get(i).timestampValidBits()))

    val both = VK_QUEUE_GRAPHICS_BIT | VK_QUEUE_COMPUTE_BIT
    families.filter(family => (family.flags & both) == both).map(family => (index = family.index, timestampBits = family.timestampBits))
  }
}


object VulkanPhysicalDevice {
  /** a limit may have all of its 32 bits set */
  private def asInt(limit: Int): Int = if (limit < 0) Int.MaxValue else limit
}
