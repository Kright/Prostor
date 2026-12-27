package me.kright.prostor.scene.caster

import me.kright.prostor.scene.*
import me.kright.prostor.scene.cull.{ChosenVersion, DrawnObject}
import me.kright.prostor.scene.gpu.{ObjectBounds, ObjectExtra}
import me.kright.prostor.vulkan.DrawIndexed
import me.kright.prostor.vulkan.struct.*

/** @param rowOf  by bucket, -1 for those that cast nothing
 * @param reach  metres that the vertices of each bucket move at most
 * @param firsts the first command of each row, view after view, and the end of the last
 * @param counts of [[ShadowDraws]]
 * @param rows   of a view
 * @param room   for objects */
private[scene] final case class ShadowCullPush(origin: IVec3, objects: Int, bounds: GpuAddress[ObjectBounds], chosen: GpuAddress[ChosenVersion],
                                               extras: GpuAddress[ObjectExtra], versions: GpuAddress[LodVersion], views: GpuAddress[ShadowView],
                                               rowOf: GpuAddress[Int], reach: GpuAddress[Float], firsts: GpuAddress[Int], counts: GpuOutput[Int],
                                               commands: GpuOutput[DrawIndexed], drawn: GpuOutput[DrawnObject],
                                               viewCount: Int, rows: Int, room: Int, pad: Pad[12] = Pad()) derives GpuStruct
