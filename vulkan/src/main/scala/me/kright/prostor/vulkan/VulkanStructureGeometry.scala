package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.StructPart.copyInto
import org.lwjgl.system.MemoryUtil.memPutLong
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.KHRAccelerationStructure.{VK_GEOMETRY_TYPE_INSTANCES_KHR, VK_GEOMETRY_TYPE_TRIANGLES_KHR}
import org.lwjgl.vulkan.VK10.VK_FORMAT_R32G32B32_SFLOAT

/** What a [[VulkanStructure]] is built of, as Vulkan is told of it: filled again and again without allocation. */
private[vulkan] final class VulkanStructureGeometry extends AutoCloseable {
  private val scope = new CloseableScope
  private val triangles = scope(VkAccelerationStructureGeometryTrianglesDataKHR.calloc()).sType$Default().vertexFormat(VK_FORMAT_R32G32B32_SFLOAT)
  private val instances = scope(VkAccelerationStructureGeometryInstancesDataKHR.calloc()).sType$Default()

  val vk: VkAccelerationStructureGeometryKHR = scope(VkAccelerationStructureGeometryKHR.calloc()).sType$Default()

  /** @param positions of the first vertex, three `float`s at the start of every `stride` bytes; 0 for the size alone, as `indices` */
  def setTriangles(positions: Long, stride: Int, vertices: Int, indices: Long, indexType: VulkanIndexType): Unit = {
    triangles.vertexStride(stride).maxVertex(vertices - 1).indexType(indexType.vk)
    memPutLong(triangles.address() + VkAccelerationStructureGeometryTrianglesDataKHR.VERTEXDATA, positions)
    memPutLong(triangles.address() + VkAccelerationStructureGeometryTrianglesDataKHR.INDEXDATA, indices)
    triangles.copyInto(vk.geometryType(VK_GEOMETRY_TYPE_TRIANGLES_KHR), VkAccelerationStructureGeometryKHR.GEOMETRY)
  }

  /** @param first of a [[VulkanStructureInstance]]; 0 for the size alone */
  def setInstances(first: Long): Unit = {
    memPutLong(instances.address() + VkAccelerationStructureGeometryInstancesDataKHR.DATA, first)
    instances.copyInto(vk.geometryType(VK_GEOMETRY_TYPE_INSTANCES_KHR), VkAccelerationStructureGeometryKHR.GEOMETRY)
  }

  override def close(): Unit = scope.close()
}
