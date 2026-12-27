package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dRotor
import me.kright.prostor.view.GpuView
import me.kright.prostor.vulkan.struct.*

/** @param toWorld   turns the equator of J2000 into the world
 * @param rectangle of the display in the picture: x, y, width, height, pixels from the top left
 * @param flows     1 or 0, see [[StarPoints.starsFlow]]
 * @param twinkle   0 is not at all, 1 as nature does
 * @param time      of the twinkling, see [[StarPoints.twinkleTime]] */
private[sky] final case class StarPointsPush(toWorld: Pga3dRotor, rectangle: IVec4, bend: AirBend, views: GpuAddress[GpuView], stars: GpuAddress[SkyStar], sky: GpuUntypedAddress,
                                             flows: Int, twinkle: Float, time: UInt, pad: Pad[12] = Pad()) derives GpuStruct
