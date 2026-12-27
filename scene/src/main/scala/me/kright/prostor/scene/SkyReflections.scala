package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.immutable.ArraySeq

/** the sky alone, as rough as the surface is */
object SkyReflections extends SceneReflections {
  override def glsl(surfaceLight: GlslPiece, lens: GlslPiece): GlslPiece = new GlslPiece("sky_reflections", ArraySeq.empty,
    """// gives: const bool seesLights; vec3 mirroredLight(Surface s, SurfacePoint at, Reflector r, vec3 triangle, float roughness)
      |// takes: brdf, environment, scene_push, surface
      |const bool seesLights = false;
      |vec3 mirroredLight(Surface s, SurfacePoint at, Reflector r, vec3 triangle, float roughness) {
      |  return skyRadiance(push.sky, at.place, reflect(-at.toEye, s.normal), roughness);
      |}
      |""".stripMargin, surfaceLight)

  override val types: ArraySeq[MaterialType[?]] = ArraySeq.empty

  override def isPossible(device: VulkanDevice): Boolean = true
}
