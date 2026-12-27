package me.kright.prostor.raytracing

import me.kright.prostor.vulkan.struct.GpuStruct

/** of a [[me.kright.prostor.scene.MaterialType]] that has none */
private[raytracing] final case class NoParameters(unread: Int = 0) derives GpuStruct
