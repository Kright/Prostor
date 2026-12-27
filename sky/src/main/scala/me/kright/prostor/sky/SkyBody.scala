package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.Illuminance
import me.kright.prostor.vulkan.struct.{FixedArray, GpuStruct, Pad}

/** The sun or the moon on the GPU.
 *
 * @param radius      of the disc, radians
 * @param illuminance above the air
 * @param disc        cd/m² above the air, before the shading over the disc
 * @param dark        what is added all over the disc: the moon in the light of the Earth
 * @param litFrom     the direction of the sun, for the moon */
private[sky] final case class SkyBody(towards: Pga3dVector, radius: Float,
                                      illuminance: Illuminance, isMoon: Int,
                                      disc: PerChannel, pad0: Pad[4],
                                      dark: PerChannel, pad1: Pad[4],
                                      litFrom: Pga3dVector, pad2: Pad[4]) derives GpuStruct


private[sky] object SkyBody {
  /** geometric, in green light: Mallama, Krobusek and Pavlov, 2017 */
  private val earthAlbedo = 0.434
  /** its radius */
  private val moonMetres = 1_737_400.0

  /** the sun and the moon; without a moon the second is not read */
  def of(state: SkyState): FixedArray[SkyBody, 2] = {
    val ofSun = sun(state.planet, state.sun)
    val shining = state.moon
    FixedArray[SkyBody, 2](Array(ofSun, if (shining == null) ofSun else moon(state.planet, shining, state.sun)))
  }

  private def sun(planet: Planet, towards: Pga3dVector): SkyBody = {
    // the mean of 1 - 0.6 * (1 - cos) over a disc
    shining(planet.sunlight, planet.sunRadius, towards, litFrom = towards, meanShade = 0.8, dark = PerChannel.zero, isMoon = 0)
  }

  /** its brightness by the phase after Allen, as Krisciunas and Schaefer 1991 have it, the shade of its disc after Lommel and Seeliger */
  private def moon(planet: Planet, towards: Pga3dVector, sun: Pga3dVector): SkyBody = {
    val phase = Math.acos(Math.clamp(-(sun antiDotI towards), -1.0, 1.0))
    val degrees = Math.toDegrees(phase)
    val share = Math.pow(10, -0.4 * (0.026 * degrees + 4e-9 * degrees * degrees * degrees * degrees))
    val moonlight = planet.moonlight * share

    val half = Math.clamp(phase / 2, 1e-6, Math.PI / 2 - 1e-3)
    val meanShade = 0.5 * (1 + Math.sin(half) * Math.tan(half) * Math.log(Math.tan(half / 2)))
    shining(moonlight, planet.moonRadius, towards, litFrom = sun, meanShade, dark = byEarth(planet, phase), isMoon = 1)
  }

  /** The Earth is in the sky of the moon what the moon is in ours, near its full while that is near its new, and the light comes back the way it went, as from a full moon. */
  private def byEarth(planet: Planet, phase: Double): PerChannel = {
    val earth = earthAlbedo * Math.pow(planet.radius / (moonMetres / Math.sin(planet.moonRadius)), 2)
    // of a ball that sends light back evenly
    val lit = (Math.sin(phase) - phase * Math.cos(phase)) / Math.PI
    PerChannel(planet.moonlight) * (earth * lit / solidAngle(planet.moonRadius))
  }

  private def solidAngle(radius: Double): Double = Math.PI * Math.sin(radius) * Math.sin(radius)

  private def shining(light: Illuminance, radius: Double, towards: Pga3dVector, litFrom: Pga3dVector, meanShade: Double,
                      dark: PerChannel, isMoon: Int): SkyBody = {
    SkyBody(towards, radius.toFloat, light, isMoon,
      disc = PerChannel(light) * (1 / (solidAngle(radius) * meanShade)), Pad(), dark, Pad(), litFrom, Pad())
  }
}
