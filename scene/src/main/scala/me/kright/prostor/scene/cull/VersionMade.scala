package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.{GpuStruct, GpuUntypedAddress}

/** @param address of what a [[me.kright.prostor.scene.ReadyVersions]] has made of a version, 0 while it has nothing */
private[prostor] final case class VersionMade(address: GpuUntypedAddress) derives GpuStruct
