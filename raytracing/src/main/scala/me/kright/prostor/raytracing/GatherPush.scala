package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.scene.cull.ChosenVersion
import me.kright.prostor.scene.LodVersion
import me.kright.prostor.scene.gpu.{ObjectBounds, ObjectPlace}
import me.kright.prostor.vulkan.VulkanStructureInstance
import me.kright.prostor.vulkan.struct.*

/** @param eye     from `origin`, as all places in the structure are
 *  @param kinds   of [[RayThing.kindOf]] by the number of a bucket
 *  @param stamps  by the number of a version, `time` of the last call that has met it
 *  @param answer  as [[RayAnswer]] reads it
 *  @param room    for instances */
private[raytracing] final case class GatherPush(origin: IVec3, objects: Int, eye: Pga3dVector, metres: Float,
                                                bounds: GpuAddress[ObjectBounds], places: GpuAddress[ObjectPlace], versions: GpuAddress[LodVersion],
                                                chosen: GpuAddress[ChosenVersion], bottoms: GpuAddress[RayBottomRow], kinds: GpuAddress[Int],
                                                stamps: GpuOutput[Int], answer: GpuOutput[Int], instances: GpuOutput[VulkanStructureInstance],
                                                room: Int, time: Int) derives GpuStruct
