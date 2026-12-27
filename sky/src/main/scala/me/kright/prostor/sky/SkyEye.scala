package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

/** What the tables of an eye are computed from.
 *
 * @param height       of the eye above the ground
 * @param originHeight of the origin of the frame
 * @param dip          the horizon is so far below the horizontal, radians
 * @param azimuth      of the sun, from z to x
 * @param clear        metres within which the air is left out, by [[SkyEye.clearWithin]]
 * @param scale        what cd/m² are multiplied by in the tables, so that a half holds noon and night */
private[sky] final case class SkyEye(planet: SkyPlanet,
                                     bodies: FixedArray[SkyBody, 2],
                                     bodyCount: Int, height: Float, originHeight: Float, dip: Float, clear: Float,
                                     azimuth: Float, scale: Float, transmittance: GpuTexture, scattered: GpuTexture,
                                     linear: GpuSampler, pad: Pad[8] = Pad()) derives GpuStruct


/** What the functions of the environment read.
 *
 * @param bodies where they stand now, for their discs; those of `eye` are seen from the grid of [[SkyState.forTables]]
 * @param bend   by which their discs are seen elsewhere, and flat when they are low
 * @param moon   what an eye gets of its light */
private[sky] final case class SkyData(eye: SkyEye, bodies: FixedArray[SkyBody, 2], bend: AirBend, seen: GpuTextureArray, mirrored: GpuTextureArray,
                                      illuminance: GpuTexture, aerial: GpuTexture, face: SkyFace,
                                      moon: MoonSeen) derives GpuStruct


private[sky] object SkyEye {
  def apply(state: SkyState, air: AirTables): SkyEye = {
    val planet = state.planet
    val sun = state.sun
    val height = heightOver(planet, state.originHeight)
    SkyEye(
      planet = SkyPlanet(planet),
      bodies = SkyBody.of(state),
      bodyCount = if (state.moon == null) 1 else 2,
      height = height.toFloat, originHeight = state.originHeight.toFloat,
      dip = Math.atan2(Math.sqrt(height * (2 * planet.radius + height)), planet.radius).toFloat,
      clear = clearWithin(planet).toFloat,
      azimuth = Math.atan2(sun.x, sun.z).toFloat,
      scale = scaleFor(planet, sun).toFloat,
      transmittance = air.transmittance.whole.texture, scattered = air.scattered.whole.texture, linear = air.linear)
  }

  /** The origin of a frame is below the eye by half a metre in the mean. Under the sea and over the air the sky is that at their edge. */
  def heightOver(planet: Planet, originHeight: Double): Double = Math.clamp(originHeight + 0.5, 0.5, planet.airHeight - 1)

  /** metres in which the densest air there is takes 1/2000: 5 on a clear day, 0.006 in a fog of 50 m */
  def clearWithin(planet: Planet): Double = {
    val layers = ArraySeq(planet.molecules, planet.haze, planet.fog).map(_.extinction)
    1 / (2000 * Math.max(Math.max(layers.map(_.r).sum, layers.map(_.g).sum), Math.max(layers.map(_.b).sum, 1e-12)))
  }

  /** a power of two, so that another one changes nothing: the sky of dusk halves with every degree of the sun, and more */
  private def scaleFor(planet: Planet, sun: Pga3dVector): Double = {
    val degreesUnder = -Math.toDegrees(Math.asin(Math.clamp(sun.y, -1.0, 1.0)))
    val ofSun = Math.max(planet.sunlight.r, Math.max(planet.sunlight.g, planet.sunlight.b)) / 130_000
    Math.pow(2, Math.round(Math.clamp(1.3 * degreesUnder, 0, 16) - 4 - Math.log(ofSun) / Math.log(2)).toDouble)
  }
}
