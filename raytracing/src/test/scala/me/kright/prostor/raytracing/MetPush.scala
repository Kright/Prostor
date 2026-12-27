package me.kright.prostor.raytracing

import me.kright.prostor.vulkan.TestRay
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuOutput, GpuStruct, GpuUntypedAddress, Pad}

final case class MetPush(rays: GpuAddress[TestRay], met: GpuOutput[MetThing], through: GpuUntypedAddress, count: Int, pad: Pad[4] = Pad()) derives GpuStruct
