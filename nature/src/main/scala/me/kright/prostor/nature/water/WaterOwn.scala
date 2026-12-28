package me.kright.prostor.nature.water

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuTexture}

/** the parameters of the material of water */
private[nature] final case class WaterOwn(frame: GpuAddress[WaterFrame], sandMap: GpuTexture, noise: GpuTexture) derives GpuStruct
