package me.kright.prostor.vulkan

import me.kright.gametools.util.closeOnFailure
import me.kright.prostor.vulkan.struct.GpuUntypedAddress
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.KHRAccelerationStructure.*

import scala.util.Using

/** What rays are traced through, an acceleration structure of Vulkan: of triangles, or of instances of those. Its maker fills it by
 * [[VulkanCommandList.build]], again when it likes.
 *
 * @param most         triangles or instances, no more are built into it; 0 for a copy, which only [[VulkanStructureBuilder.copySmaller]] fills
 * @param bytes        given by Vulkan for that many
 * @param scratchBytes what a building needs beside it, or a refit */
final class VulkanStructure private(label: String, memory: VulkanStructureMemory, val kind: VulkanStructureKind, val most: Int,
                                    val bytes: Long, val scratchBytes: Long)(using VulkanDevice) extends VulkanResource(label) {
  private val place = memory.take(bytes)
  scope.onClose(memory.give(place.block, place.allocation))

  val handle: Long = scope.closeOnFailure(VulkanCall.handle("vkCreateAccelerationStructureKHR") { (stack, made) =>
    val info = VkAccelerationStructureCreateInfoKHR.calloc(stack).sType$Default().buffer(place.block.buffer.handle).offset(place.offset).size(bytes).`type`(kind.vk)
    vkCreateAccelerationStructureKHR(device.vk, info, null, made)
  })
  scope.onClose(vkDestroyAccelerationStructureKHR(device.vk, handle, null))
  scope.closeOnFailure(device.names.set(VK_OBJECT_TYPE_ACCELERATION_STRUCTURE_KHR, handle, label))

  /** for `accelerationStructureEXT(address)` in a shader, and for [[VulkanStructureInstance]] */
  val address: GpuUntypedAddress = GpuUntypedAddress(Using.resource(MemoryStack.stackPush()) { stack =>
    vkGetAccelerationStructureDeviceAddressKHR(device.vk, VkAccelerationStructureDeviceAddressInfoKHR.calloc(stack).sType$Default().accelerationStructure(handle))
  })
  scope.closeOnFailure(device.addresses.add(address.bits, bytes, this))
  scope.onClose(device.addresses.remove(address.bits))
  made()

  /** of its part of [[VulkanStructureMemory]], which has them already */
  override def allocatedBytes: Long = 0L

  override def shape: String = s"a structure of $most ${kind.of}, $bytes bytes"
}


object VulkanStructure {
  /** @param most     triangles
   *  @param vertices that their indices may name
   *  @param moves    the vertices will, and [[VulkanStructureBuilder.refit]] follows them */
  def ofTriangles(label: String, memory: VulkanStructureMemory, most: Int, vertices: Int, indexType: VulkanIndexType, moves: Boolean = false)
                 (using VulkanDevice): VulkanStructure = {
    sized(label, memory, if (moves) VulkanStructureKind.MovingTriangles else VulkanStructureKind.Triangles, most)(_.setTriangles(positions = 0L, stride = 12, vertices, indices = 0L, indexType))
  }

  def ofInstances(label: String, memory: VulkanStructureMemory, most: Int)(using VulkanDevice): VulkanStructure = {
    sized(label, memory, VulkanStructureKind.Instances, most)(_.setInstances(first = 0L))
  }

  /** of triangles, for [[VulkanStructureBuilder.copySmaller]]
   *
   * @param bytes of [[VulkanStructureSizes]] */
  def ofCopy(label: String, memory: VulkanStructureMemory, bytes: Long)(using VulkanDevice): VulkanStructure =
    new VulkanStructure(label, memory, VulkanStructureKind.Triangles, most = 0, bytes, scratchBytes = 0L)

  /** of any buffer that may hold triangles or instances; it costs nothing (4080) */
  private[vulkan] def inputUsage(using device: VulkanDevice): Int =
    if (device.has(VulkanFeature.RayQuery)) VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_BUILD_INPUT_READ_ONLY_BIT_KHR else 0

  private def sized(label: String, memory: VulkanStructureMemory, kind: VulkanStructureKind, most: Int)
                   (set: VulkanStructureGeometry => Unit)(using device: VulkanDevice): VulkanStructure = {
    require(most > 0, s"$label: a structure of $most ${kind.of}")
    val (bytes, scratchBytes) = Using.resources(MemoryStack.stackPush(), new VulkanStructureGeometry) { (stack, geometry) =>
      set(geometry)
      val info = VkAccelerationStructureBuildGeometryInfoKHR.calloc(stack).sType$Default()
        .`type`(kind.vk)
        .flags(kind.flags)
        .mode(VK_BUILD_ACCELERATION_STRUCTURE_MODE_BUILD_KHR)
        .geometryCount(1)
        .pGeometries(VkAccelerationStructureGeometryKHR.create(geometry.vk.address(), 1))
      val sizes = VkAccelerationStructureBuildSizesInfoKHR.calloc(stack).sType$Default()
      vkGetAccelerationStructureBuildSizesKHR(device.vk, VK_ACCELERATION_STRUCTURE_BUILD_TYPE_DEVICE_KHR, info, stack.ints(most), sizes)
      (sizes.accelerationStructureSize(), Math.max(sizes.buildScratchSize(), sizes.updateScratchSize()))
    }
    new VulkanStructure(label, memory, kind, most, bytes, scratchBytes)
  }
}
