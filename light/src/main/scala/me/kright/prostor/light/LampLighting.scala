package me.kright.prostor.light

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.SceneLighting

/** Lamps in a scene: it draws with [[FrameLamps]]. */
object LampLighting extends SceneLighting {
  override val glsl: GlslPiece = LightGlsl.surfaces
  override val lensGlsl: GlslPiece = LightGlsl.lensGlow
  override val viewGlsl: GlslPiece = LightGlsl.lightRead
}
