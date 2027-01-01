package me.kright.prostor.nature.ground

import me.kright.prostor.nature.GroundPaint
import me.kright.prostor.scene.MaterialRow
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, Pad}

/** Of a [[RayGrid]], for the shader of its colours.
 *
 * @param x metres of its first corner, as `z`
 * @param firstPixel its row in the picture */
private[nature] final case class RayTile(row: MaterialRow, paint: GpuAddress[GroundPaint], x: Int, z: Int, cell: Float, firstPixel: Float, pad: Pad[8] = Pad()) derives GpuStruct
