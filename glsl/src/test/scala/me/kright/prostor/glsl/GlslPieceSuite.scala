package me.kright.prostor.glsl

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.VulkanShaderStage
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Using

final case class Lamp(place: Pga3dVector, power: Float) derives GpuStruct

final case class LampPush(lamps: GpuAddress[Lamp]) derives GpuStruct

class GlslPieceSuite extends AnyFunSuite {
  private val base = new GlslPiece("base", ArraySeq(GpuStruct[Lamp]), "float powerOf(Lamp lamp) {\n  return lamp.power;\n}\n")
  private val near = new GlslPiece("near", ArraySeq(GpuStruct[Lamp]), "float near(Lamp lamp) {\n  return powerOf(lamp) * 2.0;\n}\n", base)
  private val far = new GlslPiece("far", ArraySeq.empty, "float far(Lamp lamp) {\n  return powerOf(lamp) * 0.5;\n}\n", base)

  private val head =
    """layout(local_size_x = 1) in;
      |layout(push_constant) uniform Push { LampPush push; };
      |layout(std430, binding = 0) buffer Result { float result; };
      |""".stripMargin

  private def shader(main: String, uses: GlslPiece*): GlslPiece = {
    new GlslPiece("shader", ArraySeq(GpuStruct[LampPush]), s"${head}void main() {\n  $main\n}\n", uses*)
  }

  test("a piece used directly and through two others stands once, before them, and so do the structures of all") {
    val lamps = shader("result = near(push.lamps.at[0]) + far(push.lamps.at[1]) + powerOf(push.lamps.at[2]);", far, near, base)
    val order = "#line 1 \"(\\w+)\"".r.findAllMatchIn(lamps.source).map(_.group(1).nn).toSeq
    assert(order == Seq("structs", "base", "far", "near", "shader"))
    assert("struct Lamp ".r.findAllIn(lamps.source).size == 1)
    assert(compiled(lamps) > 0)
  }

  test("an error names the piece and the line of its own text: in the shader, in a piece it uses, in a piece used twice through others") {
    val wrong = "float wrong() {\n\n  return missing;\n}\n"
    assertError(shader("result = missing;", near, far), "shader:5: error: 'missing'")
    assertError(shader("result = 1.0;", new GlslPiece("wrong", ArraySeq.empty, wrong, near), far), "wrong:3: error: 'missing'")
    val deep = new GlslPiece("deep", ArraySeq.empty, wrong)
    val left = new GlslPiece("left", ArraySeq.empty, "float left() { return wrong(); }", deep)
    val right = new GlslPiece("right", ArraySeq.empty, "float right() { return wrong(); }", deep)
    assertError(shader("result = left() + right();", left, right), "deep:3: error: 'missing'")
  }

  test("a text without a line break at its end does not spoil the lines of the next one") {
    val short = new GlslPiece("short", ArraySeq.empty, "float two() { return 2.0; }")
    assertError(shader("result = two() + missing;", short), "shader:5: error: 'missing'")
  }

  test("two different pieces of one name are refused, and who uses them is named") {
    val other = new GlslPiece("base", ArraySeq.empty, "float other() { return 1.0; }")
    val message = intercept[IllegalArgumentException](shader("", near, other).source).getMessage.nn
    assert(message.contains("two pieces of GLSL are named base, both are used by shader"))
  }

  test("one text made twice under one name is one piece, unless it stands on others") {
    def two(uses: GlslPiece*): GlslPiece = new GlslPiece("two", ArraySeq.empty, "float two() { return 2.0; }\n", uses*)

    val four = new GlslPiece("four", ArraySeq.empty, "float four() { return two() * two(); }\n", two())
    assert(compiled(shader("result = two() + four();", four, two())) > 0)
    intercept[IllegalArgumentException](shader("", four, two(base)).source)
  }

  test("a piece switches on an extension for itself, after the texts of others") {
    val eyes = new GlslPiece("eyes", ArraySeq.empty, "#extension GL_EXT_shader_explicit_arithmetic_types_int64 : require\nuint64_t wide() { return 1ul; }")
    assert(compiled(shader("result = float(wide());", near, eyes)) > 0)
  }

  /** the bytes of SPIR-V */
  private def compiled(shader: GlslPiece): Long = {
    Using.resource(new ShadercCompiler)(_.compile(VulkanShaderStage.Compute, shader.source, shader.name).words.byteSize)
  }

  private def assertError(shader: GlslPiece, message: String): Unit = {
    val error = intercept[IllegalArgumentException](compiled(shader)).getMessage.nn
    assert(error.contains(message), error)
  }
}
