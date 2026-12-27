package me.kright.prostor.tone

import me.kright.prostor.view.EyeScreen
import me.kright.prostor.vulkan.struct.*

/** @param index   of the display in `screens`
 * @param stride  pixels between samples
 * @param scale   of the picture
 * @param width   radians, the deviation of what the eye attends to
 * @param whole   the count of a sample straight ahead, over the steradians of a pixel
 * @param first   the binary logarithm of cd/m² of the first bin
 * @param depth   of the picture, for the colour of the light to be counted too, behind the bins; `picture` once more for no colour */
private[tone] final case class MeterPush(screens: GpuAddress[EyeScreen], counts: GpuOutput[UInt], glare: GpuAddress[GlareData], picture: GpuTextureArray, index: Int, stride: Int,
                                            scale: Float, width: Float, whole: Float, first: Float, perStop: Float, bins: Int, depth: GpuTextureArray) derives GpuStruct
