package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

private[scene] final case class CommandsMeshletsPush(commands: CommandsPush, frame: GpuAddress[MeshletFrame]) derives GpuStruct
