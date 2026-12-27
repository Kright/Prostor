package me.kright.prostor.scene.cull

import me.kright.prostor.scene.CullView
import me.kright.prostor.scene.gpu.ObjectBounds
import me.kright.prostor.vulkan.struct.*

/** @param origin of the frame
 * @param reach  metres that the vertices of each bucket move at most
 * @param seen   two words of bits for each group and list
 * @param counts of commands, for each list, row and group
 * @param rows   of a list */
private[scene] final case class CullPush(origin: IVec3, objects: Int, bounds: GpuAddress[ObjectBounds], chosen: GpuAddress[ChosenVersion],
                                         views: GpuAddress[CullView], seen: GpuOutput[Int], counts: GpuOutput[Int],
                                         viewCount: Int, lists: Int, rows: Int, samples: Int, reach: GpuAddress[Float]) derives GpuStruct
