package me.kright.prostor.light

import me.kright.prostor.view.GpuView
import me.kright.prostor.glsl.{GlslPiece, ReplacingCompiler, ShadercCompiler}
import me.kright.prostor.vulkan.VulkanShaderStage
import me.kright.prostor.vulkan.struct.GpuStruct
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Using

class LightGlslSuite extends AnyFunSuite {
  private val calls = ArraySeq(
    LightGlsl.candela -> "candela(lamp, up, 0.0)",
    LightGlsl.shadowFilter -> "vec3(litShare(sampling, ShadowPlace(0, 1.0, vec4(0.0, 0.0, 1.0, 1.0), vec2(0.5), 0.5, vec2(0.0), 0.0)))",
    LightGlsl.sunShadow -> "vec3(sunShare(uvec2(0), 0, up, up))",
    LightGlsl.lampGrid -> "vec3(lampOf(lampsHere(lampListAt(uvec2(0)), 0, up), 0))",
    LightGlsl.lampRay -> "lampRay(lamp, ivec3(0), up).towards",
    LightGlsl.lampShadow -> "vec3(lampShare(uvec2(0), 0, up, up))",
    LightGlsl.airLight -> "airLamp(uvec2(0), up, airLampCount(uvec2(0), up), 1.0, up, result.x) + vec3(airSunShare(uvec2(0), up, up, 1.0))",
    LightGlsl.lampLens -> "vec3(pointShare(lensArea(lamp, up), lensWidth(lamp), pixelAngle(view, up), 4.0))",
    LightGlsl.lensGlow -> "lensGlow(uvec2(0), 0, view)")

  private def shader(uses: Seq[GlslPiece], sum: String): GlslPiece = new GlslPiece("shader", ArraySeq(GpuStruct[LampRow], GpuStruct[ShadowSampling], GpuStruct[GpuView]),
    s"""layout(local_size_x = 1) in;
       |layout(std430, binding = 0) buffer Data { LampRow lamp; vec4 result; ShadowSampling sampling; GpuView view; };
       |void main() {
       |  vec3 up = vec3(0.0, 1.0, 0.0);
       |  result = vec4($sum, 0.0);
       |}
       |""".stripMargin, uses*)

  for ((name, uses, sum) <- calls.map((piece, call) => (piece.name, ArraySeq(piece), call)) :+
    ("all together", calls.map(_._1), calls.map(_._2).mkString(" + "))) {
    test(s"the shader compiles that calls what is given by: $name") {
      Using.resource(new ShadercCompiler)(shader(uses, sum).compile(_, VulkanShaderStage.Compute))
    }
  }

  test("the shader compiles that calls what is given by: lamp_light, which leaves out pixels that nobody sees") {
    val shader = new GlslPiece("shader", ArraySeq.empty,
      """layout(location = 0) in vec3 place;
        |layout(location = 0) out vec4 result;
        |void main() { result = vec4(lampLight(uvec2(0), reflectorOf(vec3(0.5), 0.0, 1.0, 0.5, place, place), place, place, dFdx(place), dFdy(place)), 1.0); }
        |""".stripMargin, LightGlsl.lampLight)
    Using.resource(new ShadercCompiler)(shader.compile(_, VulkanShaderStage.Fragment))
  }

  test("the text of the penumbra gives what the one in its place does, and shaders of light compile with it") {
    assert(LightGlsl.penumbra.name == LightGlsl.sunFilter.name && new GlslPiece("penumbra", ArraySeq.empty, LightGlsl.penumbra.text).gives == LightGlsl.sunFilter.gives)
    Using.resource(new ShadercCompiler) { compiler =>
      val used = new ReplacingCompiler(compiler, ArraySeq(LightGlsl.penumbra))
      shader(calls.map(_._1), calls.map(_._2).mkString(" + ")).compile(used, VulkanShaderStage.Compute)
      assert(used.unused.isEmpty)
    }
  }

  test("lamps and boxes refuse the penumbra of the sun, and beside it are asked for the softest edges of their own") {
    intercept[IllegalArgumentException](LampShadows(filter = ShadowFilter.Penumbra))
    intercept[IllegalArgumentException](PreciseShadows(filter = ShadowFilter.Penumbra))
    val light = LightSettings().withFilter(ShadowFilter.Hardware).withFilter(ShadowFilter.Penumbra)
    assert(light == LightSettings(sun = SunShadows(filter = ShadowFilter.Penumbra)) && light.hasPenumbra && !LightSettings().hasPenumbra)
  }

  test("a lamp takes 64 bytes, a line of the cache") {
    assert(GpuStruct.sizeOf[LampRow] == 64)
  }
}
