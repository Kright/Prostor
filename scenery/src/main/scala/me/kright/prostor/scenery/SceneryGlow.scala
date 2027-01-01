package me.kright.prostor.scenery

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.view.{DirectionalLight, Environment, EnvironmentGlsl, Radiance, Viewpoint}
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuUntypedAddress, Pad}

import scala.collection.immutable.ArraySeq

/** The warm light of a town in its haze by night, over the sky of another environment. */
final class SceneryGlow(override val below: Environment) extends Environment {
  /** cd/m² at the horizon; by day it is lost in the sky */
  var nits: Radiance = Radiance(0, 0, 0)

  override val glsl: GlslPiece = new GlslPiece("scenery_glow", ArraySeq(GpuStruct[SceneryGlowSeen]), GlslPiece.resource(getClass, "scenery_glow.glsl"), EnvironmentGlsl.renamed(below.glsl, "below")*)

  override def lights: ArraySeq[DirectionalLight] = below.lights

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress =
    list.write(SceneryGlowSeen(nits, reach = 9000, below.write(list, viewpoint))).untyped
}


object SceneryGlow {
  /** @param homes houses a hectare times their height: 100 for an old town, 1000 for one of towers
   * @param night 0 to 1 */
  def of(homes: Double, night: Double): Radiance = {
    val light = 0.028 * night * Math.clamp(Math.sqrt(homes / 100), 0.3, 2.5)
    Radiance(light * 1.0, light * 0.62, light * 0.36)
  }
}


/** @param reach metres in which the lit haze takes the place of what is behind it */
final case class SceneryGlowSeen(nits: Radiance, reach: Float, below: GpuUntypedAddress, pad: Pad[8] = Pad()) derives GpuStruct
