package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.{Affine3x4, GpuStruct, GpuUntypedAddress, UInt}

/** A thing in a [[VulkanStructure]] of instances, laid out as Vulkan reads it; all zeros are nothing.
 *
 * @param placement      of the thing in the world, `mat3x4` in GLSL
 * @param indexAndMask   24 bits that `rayQueryGetIntersectionInstanceCustomIndexEXT` gives back, over them 8 of which a ray must share one
 * @param offsetAndFlags 24 bits for `…InstanceShaderBindingTableRecordOffsetEXT`, over them `VkGeometryInstanceFlagBitsKHR`
 * @param structure      `address` of one of triangles */
final case class VulkanStructureInstance(placement: Affine3x4, indexAndMask: UInt, offsetAndFlags: UInt, structure: GpuUntypedAddress) derives GpuStruct
