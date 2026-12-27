package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.immutable.ArraySeq

/** What polished surfaces mirror. Every type of materials has pipelines with [[SkyReflections]]; one that `isTraced` has others beside them, with the functions
 * of the `SceneReflections` of its scene, for the lists whose [[SceneSelection.reflections]] are set.
 *
 * What of the scene and of `push` they may read: `DESIGN.md`, "The opening for reflections". */
trait SceneReflections {
  /** Functions, places in metres from the origin of the frame:
   * {{{
   * // cd/m² that come to the surface along the mirrored ray, not asked where it reflects nothing; r: what it makes of them, triangle: as in `SceneLighting`, roughness: that of `r`
   * vec3 mirroredLight(Surface s, SurfacePoint at, Reflector r, vec3 triangle, float roughness);
   * // whether that has the lamps and the sun in it for a surface that is `polished`: they give it no highlights then
   * const bool seesLights;
   * }}}
   *
   * @param surfaceLight [[SceneGlsl.surfaceLight]], over the `Environment` and the [[SceneLighting]] of the scene
   * @param lens         [[SceneLighting.lensGlsl]] */
  def glsl(surfaceLight: GlslPiece, lens: GlslPiece): GlslPiece

  /** Whether [[glsl]] has for [[SceneView]]`.Rays` and `RayLight` this too:
   * {{{
   * // cd/m² that rays bring along the mirrored way; share: of them in `mirroredLight`, 0 if none was sent
   * vec3 raysMet(uvec2 reflections, Surface s, SurfacePoint at, Reflector r, vec3 triangle, float roughness, out float share);
   * int raysSent;                                                              // by this pixel so far
   * }}} */
  def sendsRays: Boolean = false

  /** materials that a program marks with it */
  def types: ArraySeq[MaterialType[?]]

  /** false: everything mirrors the sky there */
  def isPossible(device: VulkanDevice): Boolean
}
