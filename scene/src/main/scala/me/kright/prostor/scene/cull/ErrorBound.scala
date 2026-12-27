package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.GpuStruct

/** the parameters of [[LodByError]] */
final case class ErrorBound(pixels: Float, band: Float) derives GpuStruct
