package me.kright.prostor.tone

import me.kright.prostor.vulkan.struct.{GpuSampler, GpuStruct, GpuTexture}

final case class RipplePush(behind: GpuTexture, linear: GpuSampler) derives GpuStruct
