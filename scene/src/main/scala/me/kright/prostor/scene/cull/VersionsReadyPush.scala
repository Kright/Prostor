package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, Pad}

private[scene] final case class VersionsReadyPush(versions: VersionsPush, ready: GpuAddress[ReadyVersionsFrame], pad: Pad[8] = Pad()) derives GpuStruct
