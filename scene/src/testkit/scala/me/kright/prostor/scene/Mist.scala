package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.{DirectionalLight, Environment, Illuminance, Viewpoint}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import scala.collection.immutable.ArraySeq

/** No light but that of the air: half of what is seen is lost in 10 metres, and 200 cd/m² of blue are in its place. */
final class Mist extends Environment {
  override val glsl: GlslPiece = new GlslPiece("mist", ArraySeq.empty,
    """vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) { return vec3(0.0, 0.0, 200.0); }
      |vec3 skyBehind(uvec2 data, vec3 from, vec3 direction) { return vec3(0.0, 0.0, 200.0); }
      |vec3 skyIlluminance(uvec2 data, vec3 normal) { return vec3(0.0); }
      |vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added) {
      |  float share = exp2(-distance(from, to) / 10.0);
      |  added = vec3(0.0, 0.0, 200.0 * (1.0 - share));
      |  return vec3(share);
      |}
      |float sunThrough(uvec2 data, vec3 place) { return 1.0; }
      |vec3 starShare(uvec2 data, vec3 from, vec3 direction) { return vec3(0.0); }
      |""".stripMargin)

  override val lights: ArraySeq[DirectionalLight] = ArraySeq(DirectionalLight(Pga3dVector.y, Illuminance(0, 0, 0)))

  override def below: Environment | Null = null

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = GpuUntypedAddress(list.write(1)(_ => Swing(0f)).bits)
}
