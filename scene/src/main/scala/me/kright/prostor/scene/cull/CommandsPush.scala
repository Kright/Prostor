package me.kright.prostor.scene.cull

import me.kright.prostor.scene.gpu.ObjectBounds
import me.kright.prostor.scene.LodVersion
import me.kright.prostor.vulkan.DrawIndexed
import me.kright.prostor.vulkan.struct.*

/** @param seen     two words of bits for each group and list
 * @param starts   in its row, for each list, row and group
 * @param rowFirst the first command of each row, among those of a list
 * @param room     the commands of a list */
private[scene] final case class CommandsPush(bounds: GpuAddress[ObjectBounds], chosen: GpuAddress[ChosenVersion], versions: GpuAddress[LodVersion],
                                             seen: GpuAddress[Int], starts: GpuAddress[Int], rowFirst: GpuAddress[Int],
                                             drawn: GpuOutput[DrawnObject], commands: GpuOutput[DrawIndexed],
                                             objects: Int, lists: Int, rows: Int, room: Int, samples: Int, pad: Pad[4] = Pad()) derives GpuStruct
