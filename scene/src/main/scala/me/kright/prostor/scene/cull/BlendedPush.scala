package me.kright.prostor.scene.cull

import me.kright.prostor.scene.LodVersion
import me.kright.prostor.vulkan.DrawIndexed
import me.kright.prostor.vulkan.struct.*

/** @param seen  as in [[CommandsPush]]
 * @param drawn  list after list
 * @param inList how many of them
 * @param allLists that `seen` is of */
private[scene] final case class BlendedPush(chosen: GpuAddress[ChosenVersion], versions: GpuAddress[LodVersion], seen: GpuAddress[Int],
                                            drawn: GpuAddress[DrawnObject], commands: GpuOutput[DrawIndexed], lists: Int, inList: Int, samples: Int, allLists: Int) derives GpuStruct
