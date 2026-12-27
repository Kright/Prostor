package me.kright.prostor.engine

import me.kright.prostor.view.{DirectionalLight, Environment, EnvironmentGlsl, Viewpoint}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuUntypedAddress
import me.kright.prostor.vulkan.VulkanCommandList

import scala.collection.immutable.ArraySeq

/** An environment of a program around another one, by what `view/README.md` tells of it, which changes nothing */
final class PassingEnvironment(override val below: Environment) extends Environment {
  override val glsl: GlslPiece = new GlslPiece("passing", ArraySeq.empty,
    """vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) { return passed_skyRadiance(data, from, direction, roughness); }
      |vec3 skyBehind(uvec2 data, vec3 from, vec3 direction) { return passed_skyBehind(data, from, direction); }
      |vec3 skyIlluminance(uvec2 data, vec3 normal) { return passed_skyIlluminance(data, normal); }
      |vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added) { return passed_airShare(data, from, to, added); }
      |float sunThrough(uvec2 data, vec3 place) { return passed_sunThrough(data, place); }
      |vec3 starShare(uvec2 data, vec3 from, vec3 direction) { return passed_starShare(data, from, direction); }
      |""".stripMargin, EnvironmentGlsl.renamed(below.glsl, "passed")*)

  override def lights: ArraySeq[DirectionalLight] = below.lights

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = below.write(list, viewpoint)
}
