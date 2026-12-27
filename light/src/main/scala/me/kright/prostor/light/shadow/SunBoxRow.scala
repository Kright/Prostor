package me.kright.prostor.light.shadow

import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dVector}
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture, Pad}

/** A [[PreciseBox]] and its map of the sun, as `sun_shadow` reads them. A place from the origin of the frame, put into the first three, gives
 * metres from the middle along the axes of the box; put into the next three, its column and row in the image, in texels, and its depth.
 *
 * @param halfSize metres
 * @param width   of a texel, as a difference of depth
 * @param side    of the image, texels
 * @param left    from here to `right`, from `top` to `bottom` the texels are of this box */
private[light] final case class SunBoxRow(x: Pga3dPlane, y: Pga3dPlane, z: Pga3dPlane, column: Pga3dPlane, row: Pga3dPlane, depth: Pga3dPlane,
                                          halfSize: Pga3dVector, width: Float,
                                          left: Float, top: Float, right: Float, bottom: Float,
                                          side: Float, map: GpuTexture, pad: Pad[8] = Pad()) derives GpuStruct
