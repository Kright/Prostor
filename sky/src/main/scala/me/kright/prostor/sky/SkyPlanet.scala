package me.kright.prostor.sky

import me.kright.prostor.view.Radiance
import me.kright.prostor.vulkan.struct.{FixedArray, GpuStruct, Pad}

/** an [[AirLayer]] on the GPU */
private[sky] final case class SkyLayer(scattering: PerChannel, scaleHeight: Float, extinction: PerChannel, forward: Float) derives GpuStruct


/** what the shaders need of a [[Planet]] */
private[sky] final case class SkyPlanet(layers: FixedArray[SkyLayer, 3],
                                        ozoneAbsorption: PerChannel, ozoneMiddle: Float,
                                        ground: PerChannel, ozoneHalfWidth: Float,
                                        nightLight: Radiance, radius: Float,
                                        airHeight: Float, sunRadius: Float, pad: Pad[8] = Pad()) derives GpuStruct


private[sky] object SkyPlanet {
  def apply(planet: Planet): SkyPlanet = SkyPlanet(
    layers = FixedArray[SkyLayer, 3](Array(planet.molecules, planet.haze, planet.fog).map { layer =>
      SkyLayer(layer.scattering, layer.scaleHeight.toFloat, layer.extinction, layer.forward.toFloat)
    }),
    ozoneAbsorption = planet.ozone.absorption, ozoneMiddle = planet.ozone.middle.toFloat,
    ground = planet.ground, ozoneHalfWidth = planet.ozone.halfWidth.toFloat,
    nightLight = planet.nightLight, radius = planet.radius.toFloat,
    airHeight = planet.airHeight.toFloat, sunRadius = planet.sunRadius.toFloat)
}
