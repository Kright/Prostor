package me.kright.prostor.text

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuSampler, GpuStruct, GpuTexture, Pad}

/** A line.
 *
 * @param width of the display, pixels, as `height`
 * @param scale pixels for a texel of the sheet
 * @param edge  the colour around the letters
 * @param signal the `ordinal` of what the pass holds
 * @param paper how bright white is there */
private[text] final case class TextPush(letters: GpuAddress[GpuLetter], width: Float, height: Float, scale: Float, color: Int, edge: Int,
                                        sheet: GpuTexture, linear: GpuSampler, signal: Int, paper: Float, pad: Pad[4] = Pad()) derives GpuStruct

/** @param x      of its left top corner on the display, pixels
 *  @param corner of the same in the sheet, texels: x and `y << 16`; so `size` */
private[text] final case class GpuLetter(x: Float, y: Float, corner: Int, size: Int) derives GpuStruct
