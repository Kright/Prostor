package me.kright.prostor.scene

import me.kright.prostor.view.{Radiance, ViewGlsl}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuUntypedAddress}
import me.kright.prostor.vulkan.{VulkanBuffer, VulkanCommandList}

import scala.collection.immutable.ArraySeq

/** @param firstShare  of the first directional light
 *  @param secondShare of all others
 *  @param lamps       cd/m² that a surface gets of `lampOf`, and the lens of a lamp by its number: once, twice, … */
final case class TestLight(firstShare: Float, secondShare: Float, lamps: Float) derives GpuStruct

/** Light by the numbers of a [[TestLight]].
 *
 * @param lampOf in GLSL, of `Reflector r, vec3 place, vec3 triangle` */
final class TestLighting(lampOf: String = "vec3(1.0)") extends SceneLighting {
  override val glsl: GlslPiece = new GlslPiece("test_lighting", ArraySeq(GpuStruct[TestLight]),
    s"""// gives: float sunShare(uvec2 light, int number, vec3 place, vec3 triangle)
       |// gives: vec3 lampLight(uvec2 light, Reflector r, vec3 place, vec3 triangle, vec3 pixelX, vec3 pixelY)
       |layout(buffer_reference, std430, buffer_reference_align = 4) readonly buffer TestLightAt { TestLight at; };
       |float sunShare(uvec2 light, int number, vec3 place, vec3 triangle) {
       |  TestLight own = TestLightAt(light).at;
       |  return number == 0 ? own.firstShare : own.secondShare;
       |}
       |vec3 lampLight(uvec2 light, Reflector r, vec3 place, vec3 triangle, vec3 pixelX, vec3 pixelY) { return TestLightAt(light).at.lamps * $lampOf; }
       |""".stripMargin, ViewGlsl.brdf)

  override val lensGlsl: GlslPiece = new GlslPiece("test_lens", ArraySeq(GpuStruct[TestLight]),
    """// gives: vec3 lensGlow(uvec2 light, int lens, GpuView view)
      |// takes: views
      |layout(buffer_reference, std430, buffer_reference_align = 4) readonly buffer TestLightAt { TestLight at; };
      |vec3 lensGlow(uvec2 light, int lens, GpuView view) { return TestLightAt(light).at.lamps * (lens + 1) * vec3(1.0, 0.5, 0.25); }
      |""".stripMargin, ViewGlsl.views)
}

/** @param written by a bracket of the same list, null for none */
final class TestFrameLight(override val lighting: SceneLighting, at: GpuAddress[TestLight], written: VulkanBuffer[TestLight] | Null = null) extends FrameLight {
  var bracketCount = 0

  override def address: GpuUntypedAddress = GpuUntypedAddress(at.bits)

  override def declareReads(list: VulkanCommandList): Unit = {
    bracketCount += 1
    if (written != null) list.reads(written)
  }
}
