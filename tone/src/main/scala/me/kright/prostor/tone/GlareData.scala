package me.kright.prostor.tone

import me.kright.prostor.view.EyeScreen
import me.kright.prostor.vulkan.struct.*

/** How a halo is read: the functions of `ToneGlsl.glareSeen`.
 *
 * @param screens  the displays of the picture, `count` of them; 0 for no glare
 * @param middleX  of the map, radians, `middleY` too
 * @param texel    radians; 0 for no glare
 * @param strength what the halo is multiplied by
 * @param moved    the share of what the screen cannot show that leaves its pixel */
final case class GlareData(halo: GpuTextureArray, linear: GpuSampler, screens: GpuAddress[EyeScreen], count: Int, middleX: Float, middleY: Float, texel: Float,
                           strength: Float, moved: Float) derives GpuStruct
