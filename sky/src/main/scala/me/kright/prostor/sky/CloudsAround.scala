package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.EyeSlices
import me.kright.prostor.vulkan.struct.*

/** What an eye that is near heaped clouds or over them reads besides [[CloudsSeen]].
 *
 * @param reach   m, where the near ones end; 0 for none
 * @param farFrom m, nearer than that there is nothing of far ones
 * @param scale   of the near ones
 * @param around  the near ones in all directions
 * @param share   of the second far picture
 * @param middle  m, as in [[CloudsSeen]] */
private[sky] final case class CloudsAround(map: EyeSlices, whole: GpuTexture, volume: GpuTexture, reach: Float, farFrom: Float,
                                           first: CloudSphere, second: CloudSphere, around: GpuTexture, scale: Float, share: Float, linear: GpuSampler,
                                           middle: Float, originHeight: Float, pad: Pad[8] = Pad()) derives GpuStruct


/** What a [[CloudKey]] has for such an eye.
 *
 * @param toKey  from a place near the origin of the frame to the same one as it was seen from the eye of the picture
 * @param reach  m, up to where clouds are left out of it
 * @param upper  the picture of the upper half of directions, `scale` that of both
 * @param metres how far clouds are in the upper one, as `metresLower`
 * @param isUp   0 for a picture that has none of this */
private[sky] final case class CloudSphere(toKey: Pga3dVector, reach: Float, upper: GpuTexture, lower: GpuTexture, metres: GpuTexture, metresLower: GpuTexture,
                                          scale: Float, isUp: Int, pad: Pad[8] = Pad()) derives GpuStruct


/** Which clouds the near ones are, for the pass that computes them.
 *
 * @param reach   m, where the last of them end
 * @param toFirst that of the [[CloudSphere]] of the first far picture, and what clouds up to `reachOfFirst` are left out of it
 * @param share   of the second picture in what is shown */
private[sky] final case class CloudsLeftOut(map: EyeSlices, toFirst: Pga3dVector, reachOfFirst: Float, toSecond: Pga3dVector, reachOfSecond: Float,
                                            reach: Float, share: Float, pad: Pad[8] = Pad()) derives GpuStruct
