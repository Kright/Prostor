package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.*

/** @param from   what the texels are the farthest of: a depth, or a level of the pyramid
 * @param corner  of the display in it
 * @param size    of the display in it: what is beyond hides nothing and is not read
 * @param to0     2x2 of `from` in a texel, then 4x4, 8x8 and 16x16 */
private[scene] final case class PyramidPush(corner: IVec2, size: IVec2, from: GpuTextureArray, layer: Int,
                                            to0: GpuStorageImage, to1: GpuStorageImage, to2: GpuStorageImage, to3: GpuStorageImage) derives GpuStruct
