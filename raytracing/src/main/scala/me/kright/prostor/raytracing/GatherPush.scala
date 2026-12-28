package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.scene.cull.{ChosenVersion, VersionMade}
import me.kright.prostor.scene.gpu.{ObjectBounds, ObjectPlace}
import me.kright.prostor.vulkan.VulkanStructureInstance
import me.kright.prostor.vulkan.struct.*

/** @param eye   from `origin`, as all places in the structure are
 *  @param kinds of [[RayThing.kindOf]] by the number of a bucket
 *  @param count one number, 0 before
 *  @param room  for instances */
private[raytracing] final case class GatherPush(origin: IVec3, objects: Int, eye: Pga3dVector, metres: Float,
                                                bounds: GpuAddress[ObjectBounds], places: GpuAddress[ObjectPlace], chosen: GpuAddress[ChosenVersion],
                                                bottoms: GpuAddress[VersionMade], kinds: GpuAddress[Int], count: GpuOutput[Int],
                                                instances: GpuOutput[VulkanStructureInstance], room: Int, pad: Pad[4] = Pad()) derives GpuStruct
