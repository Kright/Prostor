package me.kright.prostor.light.shadow

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.{GpuStruct, IVec3, Pad}

/** A [[LampMapRow]] that stays on the GPU: nothing in it is of a frame, and `row.from` is written there by [[MapRowPlacer]].
 *
 * @param inside the rest of the place after its whole `metres` */
private[light] final case class KeptMapRow(metres: IVec3, pad0: Pad[4] = Pad(), inside: Pga3dVector, pad1: Pad[4] = Pad(), row: LampMapRow) derives GpuStruct
