package me.kright.prostor.scenery.green

import me.kright.prostor.vulkan.struct.GpuStruct

/** @param glow       of what glows, 0 by day
 * @param pixelAngle radians: a lens far away is drawn no smaller than that, and as much darker */
final case class ThingOwn(glow: Float, pixelAngle: Float) derives GpuStruct
