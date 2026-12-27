package me.kright.prostor.light.lamp

import me.kright.prostor.light.LampList
import me.kright.prostor.view.GpuView
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuUntypedAddress, IVec4, Pad}

/** @param rectangle of the display in the picture: x, y, width, height, pixels from the top left */
private[light] final case class FarLampsPush(rectangle: IVec4, views: GpuAddress[GpuView], lamps: GpuAddress[LampList], sky: GpuUntypedAddress,
                                             pad: Pad[8] = Pad()) derives GpuStruct
