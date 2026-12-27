package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuTextureArray, Pad}

/** @param pyramid of [[MeshletFrame.eyes]] */
private[scene] final case class MeshletUncoveredPush(frame: GpuAddress[MeshletFrame], pyramid: GpuTextureArray, pad: Pad[4] = Pad()) derives GpuStruct
