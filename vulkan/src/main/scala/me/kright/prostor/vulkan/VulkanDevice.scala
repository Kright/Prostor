package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import org.lwjgl.PointerBuffer
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.{vkCreateDevice, vkDestroyDevice, vkGetDeviceQueue}
import org.lwjgl.vulkan.{VkDevice, VkDeviceCreateInfo, VkDeviceQueueCreateInfo, VkPhysicalDevice, VkQueue}

import java.util.concurrent.locks.{Lock, ReentrantLock}
import scala.util.Using

/** Resources take it as a `given`.
 *
 * @param made what there is before it: a device of Vulkan, and whether others will close it */
final class VulkanDevice private(val instance: VulkanInstance, val needs: VulkanNeeds, made: VulkanDevice.Made) extends AutoCloseable {
  /** @param on   a card of `instance.devices`; null for the first that has all of `needs`
   * @param make who calls Vulkan: OpenXR has a function of its own for it */
  def this(instance: VulkanInstance,
           needs: VulkanNeeds = VulkanNeeds(),
           on: VulkanPhysicalDevice | Null = null,
           make: (VkPhysicalDevice, VkDeviceCreateInfo, PointerBuffer) => Int = vkCreateDevice(_, _, null, _)) =
    this(instance, needs, VulkanDevice.own(VulkanDevice.choose(instance, needs, on), needs, make))

  val physical: VulkanPhysicalDevice = made.physical

  /** the optional ones that are switched on */
  val features: Set[VulkanFeature] = made.features

  private val scope = new CloseableScope
  scope.onClose(instance.messages.throwKept())

  val vk: VkDevice = made.queue.getDevice
  if (!made.isForeign) scope.onClose(vkDestroyDevice(vk, null))

  val names: VulkanNames = new VulkanNames(vk, has(VulkanFeature.DebugUtils))
  val allocator: VulkanAllocator = scope.addOrCloseScope(new VulkanAllocator(physical, vk, has(VulkanFeature.MemoryBudget), needs.heapBytes))
  /** also for pipelines that a program makes by calls of its own */
  val pipelineCache: VulkanPipelineCache = scope.addOrCloseScope(new VulkanPipelineCache(this, needs.pipelineFolder))
  val table: VulkanTable = scope.addOrCloseScope(new VulkanTable(this))
  val samplers: VulkanSamplers = scope.addOrCloseScope(new VulkanSamplers(this))
  val addresses: VulkanAddresses = new VulkanAddresses
  private[vulkan] val indirectDraws = new VulkanIndirectDraws(
    readsCounts = has(VulkanFeature.DrawIndirectCount),
    atOnce = if (has(VulkanFeature.MultiDrawIndirect)) physical.maxIndirectDraws else 1)
  val lifetimes: VulkanLifetimes = scope(new VulkanLifetimes(physical.name))

  val queue: VulkanQueue = scope.addOrCloseScope(new VulkanQueue(this, made.queue, made.family.index, made.family.timestampBits, made.lock))
  val uploads: VulkanUploads = scope.addOrCloseScope(new VulkanUploads(this, needs.stagingBytes, needs.loadedBytes))
  scope.onClose(queue.waitIdle())
  // a feature the maker has not switched on is told by the layer alone
  if (made.isForeign) scope.closeOnFailure(instance.messages.throwKept())

  def has(feature: VulkanFeature): Boolean = features.contains(feature)

  /** Draws of a buffer of so many commands are as many as the GPU has counted. If not, each list clears the whole buffer and draws all of it. */
  def countsDraws(commands: Int): Boolean = indirectDraws.isCounted(commands)

  /** for what cannot do without `feature` */
  private[vulkan] def requireHas(feature: VulkanFeature, label: String): Unit = {
    if (!has(feature)) throw new VulkanException(s"$label: $physical has no `${feature.vulkanName}`, ask device.has(VulkanFeature.$feature) first")
  }

  /** By the owner of the queue. Waits for the GPU, frees what is still open and throws a [[VulkanLeakException]] about it; messages of
   * validation nobody has thrown yet are thrown too. */
  override def close(): Unit = {
    queue.requireOwner()
    scope.close()
  }

  override def toString: String = physical.name
}


object VulkanDevice {
  private type Made = (physical: VulkanPhysicalDevice, features: Set[VulkanFeature], queue: VkQueue, family: (index: Int, timestampBits: Int),
    lock: Lock, isForeign: Boolean)

  /** The device of `queue`, made by somebody else and closed by them after this one. Vulkan does not tell which features it was made with:
   * all of [[VulkanNeeds.always]] must be switched on, `FeatureChain.enableNeeds` does it.
   *
   * @param family  of `queue`, for graphics and compute
   * @param lock    held here around every use of the queue; to be held by them around theirs
   * @param enabled the optional ones that were switched on, `needs.features` among them */
  def foreign(instance: VulkanInstance, queue: VkQueue, family: Int, lock: Lock, enabled: Set[VulkanFeature],
              needs: VulkanNeeds = VulkanNeeds()): VulkanDevice = {
    val physical = instance.devices.find(_.vk.address == queue.getDevice.getPhysicalDevice.address)
      .getOrElse(throw new VulkanException("the foreign device was made of another instance"))
    val extensions = VulkanInstance.enabledIn(queue.getDevice.getCapabilities).toSet
    val ofQueue = physical.queueFamilies.find(_.index == family)
    val absent = enabled.filterNot { feature =>
      physical.features.contains(feature) && feature.extensions.forall(extensions.contains)
    }
    val lacking = Option.when(ofQueue.isEmpty)(s"its queue is of the family $family, which is not for graphics and compute") ++
      absent.map(feature => s"no `${feature.vulkanName}`, though VulkanFeature.$feature is in `enabled`") ++
      physical.missing(needs, enabled, extensions)
    if (lacking.nonEmpty) throw new VulkanException(s"the foreign device on $physical: ${lacking.mkString("; ")}")

    new VulkanDevice(instance, needs,
      (physical = physical, features = enabled -- needs.without, queue = queue, family = ofQueue.get, lock = lock, isForeign = true))
  }

  private def choose(instance: VulkanInstance, needs: VulkanNeeds, on: VulkanPhysicalDevice | Null): VulkanPhysicalDevice = {
    val candidates = if (on != null) Seq(on) else instance.devices
    candidates.find(_.missing(needs).isEmpty).getOrElse {
      if (candidates.isEmpty) throw new VulkanException("no device of Vulkan on this machine")
      throw new VulkanException(candidates.map(device => s"$device: ${device.missing(needs).mkString("; ")}").mkString("\n"))
    }
  }

  private def own(physical: VulkanPhysicalDevice, needs: VulkanNeeds,
                  make: (VkPhysicalDevice, VkDeviceCreateInfo, PointerBuffer) => Int): Made = Using.resource(MemoryStack.stackPush()) { stack =>
    val present = physical.features -- needs.without
    // an extension of swapchains
    val features = if (present.contains(VulkanFeature.Swapchain)) present else present - VulkanFeature.HdrMetadata
    val family = physical.queueFamily.nn
    val chain = new FeatureChain(stack)
    chain.enableNeeds(features)
    val extensions = features.flatMap(_.extensions) ++ needs.extensions

    val queues = VkDeviceQueueCreateInfo.calloc(1, stack).sType$Default()
      .queueFamilyIndex(family.index)
      .pQueuePriorities(stack.floats(1f))
    val info = VkDeviceCreateInfo.calloc(stack).sType$Default()
      .pNext(chain.head.address())
      .pQueueCreateInfos(queues)
      .ppEnabledExtensionNames(VulkanInstance.pointersTo(extensions, stack))
    val handle = stack.mallocPointer(1)
    VulkanCall.check(make(physical.vk, info, handle), "vkCreateDevice")
    val vk = new VkDevice(handle.get(0), physical.vk, info)
    vkGetDeviceQueue(vk, family.index, 0, handle)
    (physical = physical, features = features, queue = new VkQueue(handle.get(0), vk), family = family, lock = new ReentrantLock, isForeign = false)
  }
}
