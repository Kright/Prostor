package me.kright.prostor.scene.question

import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}

/** one of [[PickPicture]]`.layers`, for the passes behind it */
private[scene] final case class PickedLayer(texels: GpuTexture) derives GpuStruct
