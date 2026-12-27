package me.kright.prostor.view

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import scala.collection.immutable.ArraySeq

/** The sky of `view/README.md`, that of the CIE for a grey day: straight up three times as bright as at the horizon, and the ground is as the horizon.
 *
 * @param horizon cd/m² */
final class Overcast(var horizon: Double) extends Environment {
  import Overcast.text

  override val glsl: GlslPiece = new GlslPiece("overcast", ArraySeq.empty, text + EnvironmentGlsl.clearAir)
  override val lights: ArraySeq[DirectionalLight] = ArraySeq.empty
  override def below: Environment | Null = null

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = list.write(1)(_ => horizon.toFloat).untyped
}


object Overcast {
  private val text =
    """layout(buffer_reference, std430, buffer_reference_align = 4) readonly buffer OvercastAt { float horizon; };
      |vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) { return vec3(OvercastAt(data).horizon * (1.0 + 2.0 * max(direction.y, 0.0))); }
      |vec3 skyBehind(uvec2 data, vec3 from, vec3 direction) { return skyRadiance(data, from, direction, 0.0); }
      |vec3 skyIlluminance(uvec2 data, vec3 normal) { return vec3(OvercastAt(data).horizon * (4.47 + normal.y * (2.1 + 0.76 * normal.y))); }
      |""".stripMargin
}
