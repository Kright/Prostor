package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.KHRAccelerationStructure.VK_QUERY_TYPE_ACCELERATION_STRUCTURE_COMPACTED_SIZE_KHR
import org.lwjgl.vulkan.VK10.*

import scala.util.Using

/** How small copies of [[VulkanStructure]]s of triangles will be, which the GPU alone knows once it has built them: `count` places for
 * [[VulkanStructureBuilder.askSmaller]]. */
final class VulkanStructureSizes(label: String, val count: Int)(using VulkanDevice) extends VulkanResource(label) {
  require(count > 0, s"$label: $count sizes")
  device.requireHas(VulkanFeature.RayQuery, label)

  val pool: Long = scope(new VulkanQueryPool(device, VK_QUERY_TYPE_ACCELERATION_STRUCTURE_COMPACTED_SIZE_KHR, count)).handle
  made()

  /** in bytes, for [[VulkanStructure.ofCopy]]; the list that has asked for it must be done */
  def apply(place: Int): Long = {
    require(place >= 0 && place < count, s"the size $place of $label, which has $count")
    Using.resource(MemoryStack.stackPush()) { stack =>
      val size = stack.mallocLong(1)
      VulkanCall.check(vkGetQueryPoolResults(device.vk, pool, place, 1, size, 8L, VK_QUERY_RESULT_64_BIT), "vkGetQueryPoolResults")
      size.get(0)
    }
  }

  override def allocatedBytes: Long = 0L

  override def shape: String = s"$count sizes of structures for rays"
}
