package me.kright.prostor.scene

import me.kright.prostor.model.MaterialSlot
import me.kright.prostor.scene.gpu.RecordChangesPush
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}

import java.lang.foreign.MemorySegment

/** The parameters of a [[MaterialType]] of one's own, a `P` for each material.
 *
 * @param changesPush what [[RecordChanges]] of `P` need
 * @param of          out of the slot of a material; the function gives the texture of a map of the slot by its name
 * @param write       into the bytes of one `P` */
final class MaterialParameters[P](val struct: GpuStruct[P],
                                  val changesPush: GpuStruct[RecordChangesPush[P]],
                                  val of: (MaterialSlot, String => GpuTexture) => P,
                                  val write: (P, MemorySegment) => Unit)
