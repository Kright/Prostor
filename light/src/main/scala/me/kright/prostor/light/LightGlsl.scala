package me.kright.prostor.light

import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.{GlslPiece, GlslReplacement}
import me.kright.prostor.light.sun.SunRow
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** The functions of light; a program may put a text of its own in place of any, by its name. `light` in them is the address of what a list
 * knows of the lamps and the maps; places are in metres from the origin of the frame.
 *
 * Smoke or haze has the light of lamps by [[airLight]], in any shader and at any place, in the views or not. */
object LightGlsl {
  /** what the numbers of a [[LampRow]] mean: its light by direction, the size of its lens */
  val candela: GlslPiece = piece("candela", ArraySeq(GpuStruct[LampRow]), LightNumbers.glsl, ViewGlsl.table, ViewGlsl.places)

  /** a place of a map of shadows, and one tap of the hardware there with its bias: what filters are made of */
  val shadowTap: GlslPiece = piece("shadow_tap", ArraySeq(GpuStruct[ShadowSampling]), ViewGlsl.table)

  /** what a map of shadows lets through at a place of it */
  val shadowFilter: GlslPiece = piece("shadow_filter", ArraySeq.empty, LightNumbers.glsl, shadowTap)

  /** what `light` points to, written by a [[FrameLamps]] */
  val lampList: GlslPiece = new GlslPiece("lamp_list", ArraySeq(GpuStruct[LampList]),
    """// gives: LampList lampListAt(uvec2 light)
      |layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer LampListAt { LampList at; };
      |LampList lampListAt(uvec2 light) { return LampListAt(light).at; }
      |""".stripMargin)

  /** which part of a place is in a [[BoxRow]] */
  val preciseBox: GlslPiece = piece("precise_box", ArraySeq.empty)

  /** [[shadowFilter]], for the sun alone */
  val sunFilter: GlslPiece = piece("sun_filter", ArraySeq.empty, shadowFilter, shadowTap)

  /** What [[ShadowFilter.Penumbra]] needs in place of [[sunFilter]]. A `ProstorApp` puts it there by its settings; without it that filter is a tent. A text of its own, for its mere
   * presence makes the shaders of surfaces slower. */
  val penumbra: GlslReplacement = new GlslReplacement(sunFilter.name, GlslPiece.resource(LightGlsl.getClass, "penumbra.glsl"), "penumbra.glsl")

  /** the share of the light of the sun at a place */
  val sunShadow: GlslPiece = piece("sun_shadow", ArraySeq(GpuStruct[SunRow]), LightNumbers.glsl, lampList, preciseBox, shadowTap, sunFilter)

  /** which lamps of it may shine into a place */
  val lampGrid: GlslPiece = piece("lamp_grid", ArraySeq.empty, LightNumbers.glsl, lampList)

  /** from a place to a lamp: the way and how much light comes along it */
  val lampRay: GlslPiece = piece("lamp_ray", ArraySeq.empty, candela, ViewGlsl.places)

  /** the share of the light of a lamp at a place */
  val lampShadow: GlslPiece = piece("lamp_shadow", ArraySeq.empty, LightNumbers.glsl, lampList, preciseBox, shadowFilter, shadowTap)

  /** what a surface makes of the light of all lamps */
  val lampLight: GlslPiece = piece("lamp_light", ArraySeq.empty, lampGrid, lampList, lampRay, lampShadow, candela, ViewGlsl.brdf)

  /** what a surface gets of all light: that of a [[LampLighting]] */
  val surfaces: GlslPiece = new GlslPiece("lamp_surfaces", ArraySeq.empty, "", sunShadow, lampLight)

  /** which maps and how many lamps are read for a place: what a `SceneView` tells of */
  val lightRead: GlslPiece = piece("light_read", ArraySeq.empty, lampGrid, lampList, preciseBox, sunShadow)
  /** the light of lamps and the shadows of things in the air, for a cube of it */
  val airLight: GlslPiece = piece("air_light", ArraySeq.empty, LightNumbers.glsl, candela, lampGrid, lampList, lampRay, lampShadow, sunShadow)

  /** how large the lens of a lamp is seen, and how much of its light is of a point */
  val lampLens: GlslPiece = piece("lamp_lens", ArraySeq.empty, candela, ViewGlsl.places, ViewGlsl.views)

  /** the light of the lens of a lamp */
  val lensGlow: GlslPiece = piece("lens_glow", ArraySeq.empty, lampList, lampLens, candela, ViewGlsl.places, ViewGlsl.views)

  /** Whole ones: how far lamps are drawn, and where the rows of maps are; the rest of these pieces is in the shaders of a scene.
   *
   * @param environment the functions of an `Environment` */
  def shaders(environment: GlslPiece): ArraySeq[GlslPiece] = ArraySeq(FarLamps.vertex(environment), ViewGlsl.pointLightFragment, MapRowPlacer.shader)

  /** a whole one */
  private[light] def shader(name: String, uses: GlslPiece*): GlslPiece = piece(name, ArraySeq.empty, uses*)

  private def piece(name: String, structs: ArraySeq[GpuStruct[?]], uses: GlslPiece*): GlslPiece = {
    new GlslPiece(name, structs, GlslPiece.resource(LightGlsl.getClass, s"$name.glsl"), uses*)
  }
}
