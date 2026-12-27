package me.kright.prostor.sky

import me.kright.prostor.vulkan.struct.*

private[sky] final case class CloudBillowsPush(layers: GpuAddress[Int], side: Int, layerCount: Int) derives GpuStruct

/** @param pass_ 0 counts the field, 1 sums the counts up, 2 writes the map */
private[sky] final case class CloudMapPush(fields: GpuOutput[Float], counts: GpuOutput[Int], target: GpuStorageImage, side: Int, countOfCounts: Int, seed: Int,
                                           pass_ : Int, pad: Pad[4] = Pad()) derives GpuStruct

private[sky] final case class CloudShadowPush(field: GpuAddress[CloudField], target: GpuStorageImage, firstRow: Int) derives GpuStruct

/** @param radius of the disc of what shines on them, radians */
private[sky] final case class CloudPenumbraPush(field: GpuAddress[CloudField], target: GpuStorageImage, shadow: GpuTexture, radius: Float, firstRow: Int) derives GpuStruct

private[sky] final case class CloudRawPush(field: GpuAddress[CloudField], target: GpuStorageImage, pad: Pad[4] = Pad()) derives GpuStruct

private[sky] final case class CloudAirPush(field: GpuAddress[CloudField], target: GpuStorageImage, raw: GpuTexture, shadow: GpuTexture, pad: Pad[4] = Pad()) derives GpuStruct

/** @param metres how far clouds are, half as fine, if it `hasMetres`
 * @param reach  m, up to where clouds are left out */
private[sky] final case class CloudPanoramaPush(field: GpuAddress[CloudField], target: GpuStorageImage, air: GpuTexture, firstRow: Int, steps: Int,
                                                metres: GpuStorageImage, hasMetres: Int, isLower: Int, reach: Float, pad: Pad[8] = Pad()) derives GpuStruct

/** @param fineness metres of distance over a metre of a step, `longStep` the least of one
 * @param isSphere whether `volume` is that of all directions, which has no `whole` */
private[sky] final case class CloudNearPush(field: GpuAddress[CloudField], left: GpuAddress[CloudsLeftOut], whole: GpuStorageImage, volume: GpuStorageImage, air: GpuTexture,
                                            steps: Int, fineness: Float, longStep: Float, isSphere: Int, pad: Pad[4] = Pad()) derives GpuStruct

/** @param sky `SkyData`
 * @param scale of what is written */
private[sky] final case class CloudMirroredPush(around: GpuAddress[CloudsAround], sky: GpuUntypedAddress, target: GpuStorageImage, scale: Float, air: GpuTexture, isUnder: Int) derives GpuStruct

private[sky] final case class CloudHighPush(field: GpuAddress[CloudField], target: GpuStorageImage, pad: Pad[4] = Pad()) derives GpuStruct

/** @param low the picture of the upper half of directions; for who is near clouds it and `lower` are small ones with near clouds in them */
private[sky] final case class CloudSeenPush(field: GpuAddress[CloudField], target: GpuStorageImage, low: GpuTexture, high: GpuTexture, air: GpuTexture,
                                            lower: GpuTexture, pad: Pad[4] = Pad()) derives GpuStruct

/** the colours of the first and of the second are multiplied by their scales */
private[sky] final case class CloudMixPush(first: GpuTexture, second: GpuTexture, target: GpuStorageImage, linear: GpuSampler,
                                           firstScale: Float, secondScale: Float, share: Float) derives GpuStruct
