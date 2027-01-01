package me.kright.prostor.scenery.streets

import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}

/** of the material of ground far away, with the noise of its waves */
private[streets] final case class FarOwn(picture: GpuTexture, noise: GpuTexture) derives GpuStruct
