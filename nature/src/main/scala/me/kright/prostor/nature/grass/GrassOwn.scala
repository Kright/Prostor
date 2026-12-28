package me.kright.prostor.nature.grass

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuTexture}

/** the parameters of the material of grass */
private[nature] final case class GrassOwn(frame: GpuAddress[GrassFrame], noise: GpuTexture, isCards: Int) derives GpuStruct
