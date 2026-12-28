package me.kright.prostor.nature

import me.kright.prostor.vulkan.struct.{FixedArray, GpuStruct, GpuTextureArray, Pad}

/** What shaders read of the land around the eye, by the functions of [[NatureGlsl.ground]]: windows of 512² texels, each next layer with texels twice as large.
 *
 * @param heights metres
 * @param looks   x and z of the normal, metres to the edge of a road, metres from its middle with a sign
 * @param marks   cover, the share of the sky that hills leave, nothing, the paint of the road
 * @param eyeX    metres from the zero of the world
 * @param lift    metres: the ground is at least so far from the eye
 * @param water   its height
 * @param grassEnd metres from the eye to the end of the [[Grass]] that shades the ground, 0 for none
 * @param reaches metres from the eye to which each layer is drawn */
final case class GroundView(heights: GpuTextureArray, looks: GpuTextureArray, marks: GpuTextureArray, water: Float,
                            eyeX: Float, eyeZ: Float, lift: Float, grassEnd: Float, reaches: FixedArray[Float, 9]) derives GpuStruct
