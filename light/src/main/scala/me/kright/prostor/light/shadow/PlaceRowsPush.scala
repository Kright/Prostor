package me.kright.prostor.light.shadow

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuOutput, GpuStruct, IVec3}

/** @param origin of the frame */
private[light] final case class PlaceRowsPush(origin: IVec3, count: Int, kept: GpuAddress[KeptMapRow], placed: GpuOutput[LampMapRow]) derives GpuStruct
