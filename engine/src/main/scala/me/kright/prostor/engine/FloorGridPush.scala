package me.kright.prostor.engine

import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTextureArray}

/** @param x      of the left edge of the image in the picture, `y` of its top one
 *  @param scale  texels of the picture for one of the image
 *  @param signal what the image holds
 *  @param paper  how bright white is there, `Screen.paperLight`
 *  @param wide   how many pixels of the image a line is */
private[engine] final case class FloorGridPush(floor: FloorView, x: Int, y: Int, scale: Float, depth: GpuTextureArray, signal: Int, paper: Float, opacity: Float, wide: Float) derives GpuStruct
