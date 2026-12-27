package me.kright.prostor.light.sun

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.light.ShadowSampling
import me.kright.prostor.light.shadow.SunBoxRow
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, Pad}

/** The light that casts, and its maps, as `sun_shadow` reads them.
 *
 * @param levels   how many of `rows` there are, the finest first
 * @param side     of their images, texels
 * @param boxCount how many of `boxes` there are, read before the levels; if none, `boxes` is anything
 * @param perBand  1 / the share of a level over which the next one takes over */
private[light] final case class SunRow(towards: Pga3dVector, levels: Int, samplings: GpuAddress[ShadowSampling], rows: GpuAddress[SunLevelRow],
                                       boxes: GpuAddress[SunBoxRow], side: Float, boxCount: Int,
                                       perBand: Float, pad: Pad[12] = Pad()) derives GpuStruct
