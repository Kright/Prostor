package me.kright.prostor.scene

import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import scala.collection.immutable.ArraySeq

/** The lights of the environment without shadows, and no lamps; there is nothing to be made for a list. */
object PlainLighting extends SceneLighting, FrameLight {
  override val glsl: GlslPiece = new GlslPiece("plain_lighting", ArraySeq.empty,
    """// gives: float sunShare(uvec2 light, int number, vec3 place, vec3 triangle)
      |// gives: vec3 lampLight(uvec2 light, Reflector r, vec3 place, vec3 triangle, vec3 pixelX, vec3 pixelY)
      |// takes: brdf
      |float sunShare(uvec2 light, int number, vec3 place, vec3 triangle) { return 1.0; }
      |vec3 lampLight(uvec2 light, Reflector r, vec3 place, vec3 triangle, vec3 pixelX, vec3 pixelY) { return vec3(0.0); }
      |""".stripMargin, ViewGlsl.brdf)

  override val lensGlsl: GlslPiece = new GlslPiece("plain_lens", ArraySeq.empty,
    """// gives: vec3 lensGlow(uvec2 light, int lens, GpuView view)
      |vec3 lensGlow(uvec2 light, int lens, GpuView view) { return vec3(0.0); }
      |""".stripMargin, ViewGlsl.views)

  override def lighting: SceneLighting = this

  override def address: GpuUntypedAddress = GpuUntypedAddress(0)
}
