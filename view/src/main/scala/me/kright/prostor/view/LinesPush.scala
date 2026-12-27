package me.kright.prostor.view

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, Pad}

/** @param x     of the rectangle of the display, pixels, as `y`, `width` and `height`
 *  @param share of the opacity of each line */
private[view] final case class LinesPush(views: GpuAddress[GpuView], lines: GpuAddress[GpuLine], x: Int, y: Int, width: Int, height: Int,
                                          share: Float, pad: Pad[12] = Pad()) derives GpuStruct
