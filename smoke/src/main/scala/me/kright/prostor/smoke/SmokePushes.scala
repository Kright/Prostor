package me.kright.prostor.smoke

import me.kright.prostor.vulkan.struct.*

private[smoke] final case class SmokeNoisePush(layers: GpuAddress[Int], pad: Pad[8] = Pad()) derives GpuStruct

private[smoke] final case class SmokeDensityPush(data: GpuAddress[SmokeData], level: Int, target: GpuStorageImage, tints: GpuStorageImage, pad: Pad[4] = Pad()) derives GpuStruct

private[smoke] final case class SmokeColumnsPush(data: GpuAddress[SmokeData], whole: GpuStorageImage, volume: GpuStorageImage,
                                                 light: GpuTexture, noise: GpuTextureArray, repeating: GpuSampler, tints: GpuTexture,
                                                 below: GpuUntypedAddress) derives GpuStruct

/** @param isLamplit with 0 `lamps`, those of the list, and `things` are anything */
private[smoke] final case class SmokeLightPush(data: GpuAddress[SmokeData], below: GpuUntypedAddress, density: GpuTexture, target: GpuStorageImage,
                                               lamps: GpuUntypedAddress, things: GpuStorageImage,
                                               level: Int, isLamplit: Int, tints: GpuTexture) derives GpuStruct

private[smoke] final case class SmokeWaysPush(data: GpuAddress[SmokeData], light: GpuTexture, target: GpuStorageImage,
                                              things: GpuTexture, isLamplit: Int) derives GpuStruct
