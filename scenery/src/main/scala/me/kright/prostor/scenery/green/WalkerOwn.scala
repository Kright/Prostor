package me.kright.prostor.scenery.green

import me.kright.prostor.vulkan.struct.GpuStruct

/** @param height metres
 * @param swing  radians of a leg from upright */
final case class WalkerOwn(height: Float, swing: Float) derives GpuStruct
