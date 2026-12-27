package me.kright.prostor.scene.bones

import me.kright.prostor.vulkan.struct.{Affine3x4, GpuStruct}

/** Where a bone takes what lies in the mesh, in the space of the node. */
private[scene] final case class BoneRow(toNode: Affine3x4) derives GpuStruct, CanEqual
