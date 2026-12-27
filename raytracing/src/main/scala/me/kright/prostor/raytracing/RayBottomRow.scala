package me.kright.prostor.raytracing

import me.kright.prostor.vulkan.struct.{GpuStruct, GpuUntypedAddress}

/** @param structure of a version of a mesh, 0 while it has none */
private[raytracing] final case class RayBottomRow(structure: GpuUntypedAddress) derives GpuStruct
