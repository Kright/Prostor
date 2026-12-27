package me.kright.prostor.raytracing

import me.kright.prostor.vulkan.struct.GpuStruct

/** @param metres  -1 for a miss
 *  @param isGlass 1 for true */
final case class MetThing(metres: Float, thing: Int, version: Int, isGlass: Int) derives GpuStruct, CanEqual
