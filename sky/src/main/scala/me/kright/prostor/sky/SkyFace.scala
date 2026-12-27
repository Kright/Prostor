package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dRotor
import me.kright.prostor.vulkan.struct.*

/** What of a sky only an eye sees, and no surface is lit by.
 *
 * @param toMoon    turns what is in the world into the axes of the moon
 * @param starlight cd/m² of all stars that are drawn as points, spread evenly: the glow of the night has them already
 * @param pixel     radians
 * @param map       of the moon
 * @param mip       of the map, as fine as the pixels
 * @param hasDiscs  0 for a view from afar: all its pixels look one way, and a disc would be all over its background or nowhere */
private[sky] final case class SkyFace(toMoon: Pga3dRotor,
                                      starlight: PerChannel, pixel: Float,
                                      map: GpuTexture, trilinear: GpuSampler, mip: Float, hasDiscs: Int) derives GpuStruct
