package me.kright.prostor.smoke

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.*
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuUntypedAddress, Pad}

import scala.collection.immutable.ArraySeq

/** even air under a black sky: a km lets through `exp(-1)` and gives the rest of 1000 cd/m². `sunlit` of the sun gets through it anywhere */
private[smoke] final class TestHaze(sunlit: Double) extends Environment {
  override val glsl: GlslPiece = new GlslPiece("test_haze", ArraySeq.empty,
    s"""// gives: vec3 skyIlluminance(uvec2 data, vec3 normal); vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness)
       |// gives: float sunThrough(uvec2 data, vec3 place)
       |// gives: vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added); vec3 skyBehind(uvec2 data, vec3 from, vec3 direction)
       |// gives: vec3 starShare(uvec2 data, vec3 from, vec3 direction)
       |vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) { return vec3(0.0); }
       |vec3 skyBehind(uvec2 data, vec3 from, vec3 direction) { return vec3(0.0); }
       |vec3 skyIlluminance(uvec2 data, vec3 normal) { return vec3(0.0); }
       |vec3 starShare(uvec2 data, vec3 from, vec3 direction) { return vec3(1.0); }
       |float sunThrough(uvec2 data, vec3 place) { return float($sunlit); }
       |vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added) {
       |  vec3 share = vec3(exp(-0.001 * length(to - from)));
       |  added = 1000.0 * (1.0 - share);
       |  return share;
       |}
       |""".stripMargin)

  override val lights: ArraySeq[DirectionalLight] = ArraySeq(DirectionalLight(Pga3dVector.y, Illuminance(80_000, 80_000, 80_000)))

  override def below: Environment | Null = null

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = {
    // nothing reads it, but an address has to be one
    list.write(PlainSky(Radiance(0, 0, 0), Pad(), Radiance(0, 0, 0), Pad())).untyped
  }
}
