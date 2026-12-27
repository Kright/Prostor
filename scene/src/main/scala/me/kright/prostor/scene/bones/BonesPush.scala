package me.kright.prostor.scene.bones

import me.kright.prostor.scene.{VertexPosition, VertexSurface}
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuOutput, GpuStruct}

/** Each address is that of the first vertex of a [[BonesPass]].
 *
 * @param bones four words a vertex, as of `BoneStream` */
private[scene] final case class BonesPush(restPositions: GpuAddress[VertexPosition], restSurfaces: GpuAddress[VertexSurface], bones: GpuAddress[Int], rows: GpuAddress[BoneRow],
                                          positions: GpuOutput[VertexPosition], surfaces: GpuOutput[VertexSurface], count: Int, hasTangents: Int) derives GpuStruct
