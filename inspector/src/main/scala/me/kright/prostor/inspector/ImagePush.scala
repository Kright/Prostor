package me.kright.prostor.inspector

import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTextureArray}

/** One look at an image.
 *
 * @param left     of the picture in what is drawn into, in pixels; for [[ImagePainter.raw]] the first texel
 * @param width    of the picture, in pixels
 * @param kind     of [[ImagePainter]]
 * @param from     what is black, in the unit of the range
 * @param factor   from what is stored to that unit; for a depth the distance of the near plane
 * @param channels of the format
 * @param isAutomatic 1 for a range that the painter finds in the image, 0 for `from` and `to`
 * @param taps     a pixel is the mean of so many places in it, across and down; for [[ImagePainter.raw]] one of so many texels */
private[inspector] final case class ImagePush(picture: GpuTextureArray, mip: Int, layer: Int, left: Int, top: Int, width: Int, height: Int,
                                              kind: Int, from: Float, to: Float, factor: Float, channels: Int, isAutomatic: Int = 0, taps: Int = 1) derives GpuStruct
