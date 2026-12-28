package me.kright.prostor.nature

import me.kright.prostor.vulkan.struct.GpuStruct

/** What shaders read of a [[Wind]], by the function of [[NatureGlsl.wind]].
 *
 * @param x       metres a second
 * @param goneX   metres that gusts have gone
 * @param seconds of the app, for what sways to and fro */
final case class WindView(x: Float, z: Float, goneX: Float, goneZ: Float, seconds: Float) derives GpuStruct
