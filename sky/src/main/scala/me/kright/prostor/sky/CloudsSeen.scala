package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.*

/** What the functions of a [[CloudySky]] read.
 *
 * @param sky    `SkyData` of a clear one
 * @param cloudy the same, whose light is that of the sky with clouds
 * @param share  of the second picture
 * @param seen   the sky as rough tables are made of it: here for what is under the horizon
 * @param isUp   whether the eye is near them or over them, and `around` is a [[CloudsAround]]; else that is of no meaning
 * @param under  for `seen`
 * @param lowest how high a direction rises, per metre, at the edge of the pictures
 * @param middle the height whose clouds stand where they are when the eye moves */
private[sky] final case class CloudsSeen(sky: GpuUntypedAddress, isNone: Int, hasHigh: Int,
                                         cloudy: GpuUntypedAddress, share: Float, isUp: Int,
                                         toLight: Pga3dVector, originHeight: Float,
                                         shiftX: Float, shiftZ: Float, base: Float, thickness: Float,
                                         middle: Float, highBase: Float, shadow: GpuTexture, air: GpuTexture,
                                         mirrored: GpuTextureArray, linear: GpuSampler, repeating: GpuSampler, seen: GpuTextureArray,
                                         first: CloudPicture, second: CloudPicture, around: GpuUntypedAddress, under: GpuSampler, lowest: Float) derives GpuStruct


/** the beginning of [[CloudsSeen]], where there are none */
private[sky] final case class NoCloudsSeen(sky: GpuUntypedAddress, isNone: Int, pad: Pad[4] = Pad()) derives GpuStruct


/** @param scale of `low`
 *  @param toKey from a place near the origin of the frame to the same one as it was seen from the eye the picture was drawn for */
private[sky] final case class CloudPicture(toKey: Pga3dVector, scale: Float, toKeyHigh: Pga3dVector, low: GpuTexture, high: GpuTexture, scaleHigh: Float, pad: Pad[8] = Pad()) derives GpuStruct
