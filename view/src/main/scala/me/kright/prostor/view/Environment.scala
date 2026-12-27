package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import scala.collection.immutable.ArraySeq

/** What is asked of a sky. Shaders are compiled with the functions of one environment; its numbers may change every frame.
 * Whoever draws a frame calls its last three through an [[EnvironmentStack]], which goes on to those [[below]]: they pass nothing on to one another. */
trait Environment {
  /** Functions over data of its own, places in metres from the origin of the frame:
   * {{{
   * vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness);     // cd/m²; roughness 0 is what is seen from there, more is for reflections
   * vec3 skyBehind(uvec2 data, vec3 from, vec3 direction);             // the same at a roughness of 0, as fine as it is: for the background alone
   * vec3 skyIlluminance(uvec2 data, vec3 normal);                      // lux from the whole sky, not occluded
   * vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added);     // what the air lets through, and in `added` what it adds, cd/m²
   * float sunThrough(uvec2 data, vec3 place);                          // the share of the first of `lights` that what stands in the air lets through
   * vec3 starShare(uvec2 data, vec3 from, vec3 direction);             // of the light of a star that stands there: less what the air takes and what hides it
   * }}}
   * The last three of a sky without air are [[EnvironmentGlsl.clearAir]]. A pass that wants the share and what is added at once takes [[EnvironmentGlsl.throughAir]]. */
  val glsl: GlslPiece

  /** The brightest first, by [[Illuminance.luminance]]: that one alone has maps of shadows, and `sunThrough` is of it. As many as one likes, or none; each is computed for every pixel. */
  def lights: ArraySeq[DirectionalLight]

  /** the data of the functions for who looks from there, good for this list; between the brackets of a list, for some compute tables here */
  def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress

  /** The one that this one stands over: the sky that smoke is in. Null for one that stands on nothing. It is the same always. */
  def below: Environment | Null

  /** Before the [[write]] of a frame.
   *
   * @param white cd/m² that the eye takes for white, 1 / exposure */
  def expose(white: Double): Unit = ()

  /** After a [[write]], once the lamps and the maps of shadows of the list are written, before anything is drawn that is seen through the air: for what lamps shine into.
   *
   * @param light what the functions of [[EnvironmentGlsl.noLamps]] read, or those of others in their place: `FrameLamps.address` for `LightGlsl.airLight` of `prostor-light` */
  def drawLit(list: VulkanCommandList, light: GpuUntypedAddress): Unit = ()

  /** After all that is opaque, before what is blended and before the resolve: for points of light beyond all things, stars.
   *
   * @param written by the uppermost of the stack in this list, for `starShare` of its `glsl`
   * @param groups  what is drawn of the picture */
  def drawFar(list: VulkanCommandList, written: GpuUntypedAddress, origin: Pga3dPoint, groups: ArraySeq[ViewGroup], picture: HdrPicture): Unit = ()
}


object Environment {
  /** what is below one may be none */
  given CanEqual[Environment | Null, Null] = CanEqual.derived
}
