package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.StructPart.copyInto
import me.kright.prostor.vulkan.VulkanStructureBuilder.*
import org.lwjgl.system.MemoryUtil.*
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.KHRAccelerationStructure.*
import org.lwjgl.vulkan.VK10.{VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, vkCmdResetQueryPool}
import org.lwjgl.vulkan.VK12.VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT

/** The commands of [[VulkanCommandList.build]], and the memory the GPU works in meanwhile, as large as the largest bracket has needed.
 * For one list at a time. */
final class VulkanStructureBuilder(label: String)(using VulkanDevice) extends VulkanResource(label) {
  device.requireHas(VulkanFeature.RayQuery, label)

  private val geometry = scope(new VulkanStructureGeometry)
  private val geometries = scope(new StructArray[VkAccelerationStructureGeometryKHR, VkAccelerationStructureGeometryKHR.Buffer](VkAccelerationStructureGeometryKHR.calloc(_)))
  private val infos = scope(
    new StructArray[VkAccelerationStructureBuildGeometryInfoKHR, VkAccelerationStructureBuildGeometryInfoKHR.Buffer](VkAccelerationStructureBuildGeometryInfoKHR.calloc(_)))
  private val ranges = scope(
    new StructArray[VkAccelerationStructureBuildRangeInfoKHR, VkAccelerationStructureBuildRangeInfoKHR.Buffer](VkAccelerationStructureBuildRangeInfoKHR.calloc(_)))
  private val copy = scope(VkCopyAccelerationStructureInfoKHR.calloc()).sType$Default().mode(VK_COPY_ACCELERATION_STRUCTURE_MODE_COMPACT_KHR)
  /** of each of `infos` */
  private var scratchOffsets = new Array[Long](8)
  private var rangePointers = memAllocPointer(8)
  scope.onClose(memFree(rangePointers))
  private val asked = memAllocLong(1)
  scope.onClose(memFree(asked))

  private var scratch: VulkanRawBuffer | Null = null
  scope.onClose {
    val last = scratch
    if (last != null) last.close()
  }
  private var scratchBytes = 0L
  private var list: VulkanCommandList | Null = null
  made()

  /** The triangles of `indices`, each index with `firstVertex` added. Whether a ray asks about them is said by it and by the instance.
   *
   * @param positions three `float`s at the start of every element; a buffer of this device, as `indices` */
  def triangles(into: VulkanStructure, positions: VulkanBuffer[?], firstVertex: Int, vertices: Int, indices: VulkanIndexSlice): Unit =
    addTriangles(into, positions, firstVertex, vertices, indices, isRefit = false)

  /** The same triangles at the places where their vertices are now, in the structure they were built into: some times cheaper than building, and rays are the slower, the less
   * the places are like those it was built at. Only positions may differ.
   *
   * @param structure of [[VulkanStructureKind.MovingTriangles]], built by a bracket before from as many vertices and indices */
  def refit(structure: VulkanStructure, positions: VulkanBuffer[?], firstVertex: Int, vertices: Int, indices: VulkanIndexSlice): Unit = {
    inlineRequire(structure.kind == VulkanStructureKind.MovingTriangles)(s"${structure.label} is refitted, and it is ${structure.shape}")
    addTriangles(structure, positions, firstVertex, vertices, indices, isRefit = true)
  }

  private def addTriangles(into: VulkanStructure, positions: VulkanBuffer[?], firstVertex: Int, vertices: Int, indices: VulkanIndexSlice, isRefit: Boolean): Unit = {
    val count = indices.count
    val open = requireInto(into, if (into.kind == VulkanStructureKind.MovingTriangles) into.kind else VulkanStructureKind.Triangles, count / 3)
    open.requireOpen(positions)
    open.requireOpen(indices.buffer)
    open.checks.requireDeclared("the positions of a structure", positions)
    inlineRequire(count % 3 == 0 && firstVertex >= 0 && vertices > 0 && vertices <= positions.count - firstVertex) {
      s"${into.label}: $count indices of ${indices.buffer.label}, and $vertices vertices from $firstVertex of " +
        s"${positions.label}, which has ${positions.count}"
    }
    geometry.setTriangles(positions.address.bits + firstVertex.toLong * positions.elementBytes, positions.elementBytes, vertices,
      indices.raw.address + indices.firstByte, indices.indexType)
    add(into, count / 3, isRefit)
  }

  /** The first `count` of them. The structures they name were built by a bracket before, and stay open while rays go through this one. */
  def instances(into: VulkanStructure, instances: VulkanBuffer[VulkanStructureInstance], count: Int): Unit = {
    val open = requireInto(into, VulkanStructureKind.Instances, count)
    open.requireOpen(instances)
    open.checks.requireDeclared("the instances of a structure", instances)
    inlineRequire(count <= instances.count)(s"${into.label}: $count of ${instances.label}, which has ${instances.count}")
    geometry.setInstances(instances.address.bits)
    add(into, count)
  }

  /** asks how small a copy of `structure` will be, which a bracket before has built */
  def askSmaller(structure: VulkanStructure, sizes: VulkanStructureSizes, place: Int): Unit = {
    val open = requireInBracket()
    open.requireOpen(structure)
    open.requireOpen(sizes)
    inlineRequire(structure.kind == VulkanStructureKind.Triangles)(s"${structure.label} is asked how small its copy will be, and it is ${structure.shape}")
    inlineRequire(place >= 0 && place < sizes.count)(s"the size $place of ${sizes.label}, which has ${sizes.count}")
    vkCmdResetQueryPool(open.vk, sizes.pool, place, 1)
    asked.put(0, structure.handle)
    vkCmdWriteAccelerationStructuresPropertiesKHR(open.vk, asked, VK_QUERY_TYPE_ACCELERATION_STRUCTURE_COMPACTED_SIZE_KHR, sizes.pool, place)
  }

  /** @param to of [[VulkanStructure.ofCopy]], with the bytes that were asked for */
  def copySmaller(from: VulkanStructure, to: VulkanStructure): Unit = {
    val open = requireInBracket()
    open.requireOpen(from)
    open.requireOpen(to)
    vkCmdCopyAccelerationStructureKHR(open.vk, copy.src(from.handle).dst(to.handle))
  }

  override def allocatedBytes: Long = {
    val memory = scratch
    if (memory == null) 0L else memory.allocatedBytes
  }

  override def shape: String = s"a builder of structures for rays, $allocatedBytes bytes"

  private[vulkan] def begin(by: VulkanCommandList): Unit = {
    val other = list
    if (other != null) throw new IllegalStateException(s"the list \"${by.label}\": $label builds for the list \"${other.label}\"")
    list = by
    geometries.clear()
    infos.clear()
    ranges.clear()
    scratchBytes = 0L
  }

  /** all that were gathered by one command, so they are built side by side */
  private[vulkan] def end(): Unit = {
    val open = list.nn
    list = null
    if (infos.size > 0) {
      val firstScratch = scratchAddress()
      val firstGeometry = geometries.filled.address0()
      val firstInfo = infos.filled.address0()
      val firstRange = ranges.filled.address0()
      var i = 0
      while (i < infos.size) {
        val info = firstInfo + i.toLong * VkAccelerationStructureBuildGeometryInfoKHR.SIZEOF
        memPutAddress(info + VkAccelerationStructureBuildGeometryInfoKHR.PGEOMETRIES, firstGeometry + i.toLong * VkAccelerationStructureGeometryKHR.SIZEOF)
        memPutLong(info + VkAccelerationStructureBuildGeometryInfoKHR.SCRATCHDATA, firstScratch + scratchOffsets(i))
        rangePointers.put(i, firstRange + i.toLong * VkAccelerationStructureBuildRangeInfoKHR.SIZEOF)
        i += 1
      }
      nvkCmdBuildAccelerationStructuresKHR(open.vk, infos.size, firstInfo, rangePointers.address0())
    }
  }

  private def requireInBracket(): VulkanCommandList = {
    val open = list
    if (open == null) throw new IllegalStateException(s"$label builds outside of its bracket: list.build(\"…\", builder) { … }")
    open
  }

  private def requireInto(into: VulkanStructure, kind: VulkanStructureKind, count: Int): VulkanCommandList = {
    val open = requireInBracket()
    open.requireOpen(into)
    inlineRequire(into.kind == kind && count >= 0 && count <= into.most)(s"$count ${kind.of} are built into ${into.label}, ${into.shape}")
    open
  }

  private def add(into: VulkanStructure, count: Int, isRefit: Boolean = false): Unit = {
    val index = infos.size
    if (index == scratchOffsets.length) {
      scratchOffsets = java.util.Arrays.copyOf(scratchOffsets, index * 2)
      rangePointers = memRealloc(rangePointers, index * 2)
    }
    geometry.vk.copyInto(geometries.next(), offset = 0)
    infos.next().sType$Default()
      .`type`(into.kind.vk)
      .flags(into.kind.flags)
      .mode(if (isRefit) VK_BUILD_ACCELERATION_STRUCTURE_MODE_UPDATE_KHR else VK_BUILD_ACCELERATION_STRUCTURE_MODE_BUILD_KHR)
      .srcAccelerationStructure(if (isRefit) into.handle else 0L)
      .dstAccelerationStructure(into.handle)
      .geometryCount(1)
    ranges.next().primitiveCount(count)
    scratchOffsets(index) = scratchBytes
    scratchBytes = roundUp(scratchBytes + into.scratchBytes, alignment)
  }

  private def scratchAddress(): Long = {
    var memory = scratch
    if (memory == null || memory.bytes < scratchBytes + alignment) {
      if (memory != null) device.lifetimes.closeLater(memory)
      memory = new VulkanRawBuffer(label, scratchBytes + alignment, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT, VulkanMemory.Gpu)
      scratch = memory
    }
    roundUp(memory.address, alignment)
  }

  private def alignment: Int = device.physical.scratchAlignment
}


private[vulkan] object VulkanStructureBuilder {
  /** @param bytes     or an address, which RADV has over 2^63: negative here, and a division would round it to the wrong side
   *  @param alignment a power of two */
  def roundUp(bytes: Long, alignment: Int): Long = (bytes + alignment - 1) & -alignment.toLong
}
