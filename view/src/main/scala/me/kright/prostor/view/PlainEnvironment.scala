package me.kright.prostor.view

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuUntypedAddress, Pad}

import scala.collection.immutable.ArraySeq

/** A sky that goes over into the ground evenly, by the height of the direction, a sun, clear air; black where all is zero.
 *
 * @param sky    straight up
 * @param ground straight down
 * @param sun    its disc is not seen */
final class PlainEnvironment(var sky: Radiance, var ground: Radiance, var sun: DirectionalLight) extends Environment {
  private var ofSun = ArraySeq(sun)

  override val glsl: GlslPiece = PlainEnvironment.glsl

  override def lights: ArraySeq[DirectionalLight] = {
    if (ofSun(0) ne sun) ofSun = ArraySeq(sun)
    ofSun
  }

  override def below: Environment | Null = null

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = {
    list.write(PlainSky(sky, Pad(), ground, Pad())).untyped
  }
}


object PlainEnvironment {
  /** The illuminance is the integral of the radiance. A lobe of GGX sees less of the slope than a mirror, two thirds of it at roughness 1:
   * that is fitted to 0.006 of the way from the ground to the sky. */
  val glsl: GlslPiece = new GlslPiece("plain_environment", ArraySeq(GpuStruct[PlainSky]),
    """// gives: vec3 skyIlluminance(uvec2 data, vec3 normal); vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness)
      |// gives: float sunThrough(uvec2 data, vec3 place)
      |// gives: vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added); vec3 skyBehind(uvec2 data, vec3 from, vec3 direction)
      |// gives: vec3 starShare(uvec2 data, vec3 from, vec3 direction)
      |layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer PlainSkyAt { PlainSky at[]; };
      |
      |vec3 plainSky(uvec2 data, float height) {
      |  PlainSky plain = PlainSkyAt(data).at[0];
      |  return mix(plain.ground, plain.sky, 0.5 + 0.5 * height);
      |}
      |
      |vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) {
      |  float alpha = roughness * roughness;
      |  return plainSky(data, direction.y * (1.0 - alpha * (0.593 - 0.26 * alpha)));
      |}
      |
      |vec3 skyBehind(uvec2 data, vec3 from, vec3 direction) {
      |  return skyRadiance(data, from, direction, 0.0);
      |}
      |
      |vec3 skyIlluminance(uvec2 data, vec3 normal) {
      |  return 3.14159265 * plainSky(data, normal.y * (2.0 / 3.0));
      |}
      |
      |""".stripMargin + EnvironmentGlsl.clearAir)
}


final case class PlainSky(sky: Radiance, pad0: Pad[4], ground: Radiance, pad1: Pad[4]) derives GpuStruct
