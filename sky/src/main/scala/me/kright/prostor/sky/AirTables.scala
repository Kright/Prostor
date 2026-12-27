package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{Illuminance, Radiance}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuSampler, GpuTexture}

/** What depends on the air of a planet alone. */
private[sky] final class AirTables(programs: SkyPrograms)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val transmittance: VulkanImage = scope.addOrCloseScope(SkyPrograms.table("sky/transmittance", SkyNumbers.transmittance))
  val scattered: VulkanImage = scope.addOrCloseScope(SkyPrograms.table("sky/scattered", SkyNumbers.scattered))
  val groundLight: VulkanImage = scope.addOrCloseScope(SkyPrograms.table("sky/ground_light", TableSize(SkyNumbers.scattered.width, 1)))
  /** around it repeats, up and down it does not */
  val linear: GpuSampler = device.samplers(VulkanSamplerInfo(VulkanFilter.Linear, wrapV = VulkanWrap.ClampToEdge))

  /** null while there is nothing in them */
  private var madeFor: Planet | Null = null

  def prepare(list: VulkanCommandList, planet: Planet): Unit = {
    val known = madeFor
    if (known == null || known != planet) {
      fill(list, planet)
      madeFor = planet
    }
  }

  def forget(): Unit = madeFor = null

  override def close(): Unit = scope.close()

  private def fill(list: VulkanCommandList, planet: Planet): Unit = {
    val written = list.write(SkyPlanet(planet))
    list.writes(transmittance.whole).compute("sky/transmittance") { compute =>
      compute.bind(programs.transmittance)
      compute.push(TransmittancePush(written, transmittance.whole.storage))
      SkyPrograms.dispatch(compute, transmittance.info.width, transmittance.info.height)
    }
    list.writes(scattered.whole).compute("sky/scattered") { compute =>
      compute.bind(programs.scattered)
      compute.push(ScatteredPush(written, scattered.whole.storage, transmittance.whole.texture, linear))
      SkyPrograms.dispatch(compute, scattered.info.width, scattered.info.height)
    }

    val oneLux = planet.copy(sunlight = Illuminance(1, 1, 1), nightLight = Radiance(0, 0, 0))
    val onGround = list.write(SkyEye(SkyState(oneLux, sun = Pga3dVector(0, 1, 0), moon = null, originHeight = 0), air = this))
    list.writes(groundLight.whole).compute("sky/ground_light") { compute =>
      compute.bind(programs.groundLight)
      compute.push(GroundLightPush(onGround, groundLight.whole.storage))
      SkyPrograms.dispatch(compute, groundLight.info.width, groundLight.info.height)
    }
  }
}
