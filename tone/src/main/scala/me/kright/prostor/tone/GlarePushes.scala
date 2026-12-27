package me.kright.prostor.tone

import me.kright.prostor.view.EyeScreen
import me.kright.prostor.vulkan.struct.*

/** @param nitsOfWhite cd/m² */
private[tone] final case class GlareGatheredPush(screens: GpuAddress[EyeScreen], count: Int, picture: GpuTextureArray,
                                                    middleX: Float, middleY: Float, texel: Float, width: Int, height: Int, nitsOfWhite: Float) derives GpuStruct

/** @param strength what the light of the other level is multiplied by */
private[tone] final case class GlareLevelPush(from: GpuTextureArray, linear: GpuSampler, strength: Float) derives GpuStruct
