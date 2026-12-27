package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.GpuStruct

/** What the functions of [[ViewGlsl.eyeSlices]] read; made by [[SlicedEyeField]].
 *
 * @param right     with `up` and `ahead` the axes of the map in the world
 * @param texel     radians
 * @param eye       m from the origin of the frame
 * @param cornerX   with `cornerY` where its first texel begins, radians
 * @param width     texels, with `height` those there are, a few of which may be outside all displays
 * @param evenly    m, up to where slices are about even; from there on each is `exp(sliceRate)` times as deep as the one before it */
final case class EyeSlices(right: Pga3dVector, texel: Float,
                           up: Pga3dVector, slices: Int,
                           ahead: Pga3dVector, sliceRate: Float,
                           eye: Pga3dVector, cornerX: Float,
                           cornerY: Float, width: Int, height: Int, evenly: Float) derives GpuStruct
