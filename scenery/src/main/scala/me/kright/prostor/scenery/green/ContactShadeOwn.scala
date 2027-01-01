package me.kright.prostor.scenery.green

import me.kright.prostor.vulkan.struct.GpuStruct

/** @param darkest share of the light of the sky that is taken at the most */
final case class ContactShadeOwn(darkest: Float) derives GpuStruct
