package me.kright.prostor.scene

import me.kright.prostor.vulkan.struct.GpuStruct

/** the parameters of [[SomeSwitching]]
 *
 * @param isHard 1 for the version that has the larger part of the samples */
final case class SwitchShare(pixels: Float, share: Float, isHard: Int) derives GpuStruct
