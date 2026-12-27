package me.kright.prostor.vulkan

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.*

/** @param metres of its length at most */
final case class TestRay(from: Pga3dVector, metres: Float, along: Pga3dVector, pad: Pad[4] = Pad()) derives GpuStruct

final case class FloatPoint(x: Float, y: Float, z: Float) derives GpuStruct

/** @param metres -1 for a miss */
final case class TestHit(metres: Float, thing: Int, triangle: Int) derives GpuStruct, CanEqual

final case class RayPush(rays: GpuAddress[TestRay], hits: GpuOutput[TestHit], through: GpuUntypedAddress, count: Int, pad: Pad[4] = Pad()) derives GpuStruct

final case class InstancePush(structure: GpuUntypedAddress, instances: GpuOutput[VulkanStructureInstance], count: Int, pad: Pad[4] = Pad()) derives GpuStruct


trait VulkanRays extends VulkanGlslSuite {
  override protected def whyCancelled(card: VulkanPhysicalDevice): String | Null =
    if (card.features.contains(VulkanFeature.RayQuery)) null else s"$card has no `${VulkanFeature.RayQuery.vulkanName}`"

  protected def rayProgram()(using VulkanDevice): VulkanProgram = computeProgram("#extension GL_EXT_ray_query : require\n" + pushing[RayPush](
    """if (i >= push.count) return;
      |  TestRay ray = push.rays.at[i];
      |  rayQueryEXT query;
      |  rayQueryInitializeEXT(query, accelerationStructureEXT(push.through), gl_RayFlagsOpaqueEXT, 0xff, ray.from, 0.0, ray.along, ray.metres);
      |  while (rayQueryProceedEXT(query)) {}
      |  TestHit hit = TestHit(-1.0, -1, -1);
      |  if (rayQueryGetIntersectionTypeEXT(query, true) == gl_RayQueryCommittedIntersectionTriangleEXT) {
      |    hit.metres = rayQueryGetIntersectionTEXT(query, true);
      |    hit.thing = rayQueryGetIntersectionInstanceCustomIndexEXT(query, true);
      |    hit.triangle = rayQueryGetIntersectionPrimitiveIndexEXT(query, true);
      |  }
      |  push.hits.at[i] = hit;""".stripMargin))

  protected def instanceAt(x: Double, y: Double, z: Double, index: Int, of: VulkanStructure): VulkanStructureInstance =
    VulkanStructureInstance(Affine3x4(1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z), UInt(index | 0xff << 24), UInt(0), of.address)
}
