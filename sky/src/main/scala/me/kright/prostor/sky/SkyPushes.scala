package me.kright.prostor.sky

import me.kright.prostor.vulkan.struct.*

private[sky] final case class TransmittancePush(planet: GpuAddress[SkyPlanet], target: GpuStorageImage, pad: Pad[4] = Pad()) derives GpuStruct

private[sky] final case class ScatteredPush(planet: GpuAddress[SkyPlanet], target: GpuStorageImage, transmittance: GpuTexture,
                                            linear: GpuSampler, pad: Pad[4] = Pad()) derives GpuStruct

private[sky] final case class GroundLightPush(eye: GpuAddress[SkyEye], target: GpuStorageImage, pad: Pad[4] = Pad()) derives GpuStruct

/** @param steps of the march from the lowest place of a ray on */
private[sky] final case class SeenPush(eye: GpuAddress[SkyEye], groundLight: GpuTexture, air: GpuStorageImage, whole: GpuStorageImage, steps: Int) derives GpuStruct

private[sky] final case class AerialPush(eye: GpuAddress[SkyEye], target: GpuStorageImage, pad: Pad[4] = Pad()) derives GpuStruct

private[sky] final case class MirroredPush(eye: GpuAddress[SkyEye], seen: GpuTextureArray, target: GpuStorageImage, roughness: Float,
                                           pad: Pad[4] = Pad()) derives GpuStruct

private[sky] final case class IlluminancePush(eye: GpuAddress[SkyEye], seen: GpuTextureArray, target: GpuStorageImage) derives GpuStruct
