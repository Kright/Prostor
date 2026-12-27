package me.kright.prostor.light.lamp

import me.kright.prostor.vulkan.struct.GpuStruct

/** a [[LampGrid]] as shaders read it */
final case class LampGridRow(near: LampCellsRow, whole: LampCellsRow) derives GpuStruct
