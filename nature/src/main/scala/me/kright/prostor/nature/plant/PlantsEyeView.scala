package me.kright.prostor.nature.plant

import me.kright.prostor.nature.PlantsEye
import me.kright.prostor.vulkan.struct.{GpuStruct, IVec3, Pad}
import me.kright.gametools.pga3d.Pga3dVector

/** What shaders read of a [[PlantsEye]].
 *
 * @param metres  with `inside` its place, as a `GpuPlaces`
 * @param allowed metres that a plant may be off for each metre to it */
private[nature] final case class PlantsEyeView(metres: IVec3, allowed: Float, inside: Pga3dVector, pad: Pad[4] = Pad()) derives GpuStruct
