package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.{GpuOutput, GpuStruct, GpuUntypedAddress, Pad}

/** @param met metres along each of 64 rays around, -1 for nothing */
final case class WhiskersPush(met: GpuOutput[Float], through: GpuUntypedAddress, eye: Pga3dVector, pad: Pad[4] = Pad()) derives GpuStruct
