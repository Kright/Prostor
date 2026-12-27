package me.kright.prostor.scene.pipeline

import me.kright.prostor.view.GpuView
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuUntypedAddress}

private[scene] final case class SkyPush(views: GpuAddress[GpuView], sky: GpuUntypedAddress) derives GpuStruct
