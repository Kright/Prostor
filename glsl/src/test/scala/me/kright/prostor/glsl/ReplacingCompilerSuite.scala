package me.kright.prostor.glsl

import me.kright.prostor.vulkan.struct.GpuStruct
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanShaderStage, VulkanSpirv}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

class ReplacingCompilerSuite extends AnyFunSuite, BeforeAndAfterAll {
  private val shaderc = new ShadercCompiler
  private var sources = ArraySeq.empty[String]
  private val recording: ShaderCompiler = (stage, source, name) => {
    sources :+= source
    shaderc.compile(stage, source, name)
  }

  private val base = new GlslPiece("base", ArraySeq(GpuStruct[Lamp]),
    "// gives: struct Beam; const float full; float powerOf(Lamp lamp)\nstruct Beam { float width; };\nconst float full = 1.0;\nfloat powerOf(Lamp lamp) {\n  return lamp.power;\n}\n")
  private val near = new GlslPiece("near.v2", ArraySeq(GpuStruct[Lamp]),
    "// gives: float near(Lamp lamp, float metres); float near(Lamp lamp)\n// takes: base\nfloat near(Lamp lamp, float metres) { return powerOf(lamp) / metres; }\n" +
      "float near(Lamp lamp) { return near(lamp, full); }", base)
  private val shader = new GlslPiece("shader.comp", ArraySeq(GpuStruct[LampPush]),
    """// gives: void main()
      |layout(local_size_x = 1) in;
      |layout(push_constant) uniform Push { LampPush push; };
      |layout(std430, binding = 0) buffer Result { float result; };
      |void main() {
      |  Beam beam = Beam(2.0);
      |  result = near(push.lamps.at[0]) + near(push.lamps.at[1], beam.width) + powerOf(push.lamps.at[2]);
      |}
      |""".stripMargin, near, base)

  override def afterAll(): Unit = shaderc.close()

  private def compiled(replacements: GlslReplacement*): VulkanSpirv = {
    shader.compile(new ReplacingCompiler(recording, replacements.to(ArraySeq)), VulkanShaderStage.Compute)
  }

  private def error(replacement: GlslReplacement): String = {
    val lines = intercept[IllegalArgumentException](compiled(replacement)).getMessage.nn
    info(lines)
    lines
  }

  test("a text in place of a piece takes the pieces before it and the structures of the piece, and all else is as it was") {
    val own = "float near(Lamp lamp) { return 7.0 * powerOf(lamp); }\nfloat near(Lamp lamp, float metres) { return near(lamp); }"
    compiled(new GlslReplacement("near.v2", own))
    val expected = shader.source.replace(s"#line 1 \"near.v2\"\n${near.text}\n", s"#line 1 \"own near.v2\"\n$own\nvoid endOfNearV2() {}\n")
    assert(sources.last == expected && expected != shader.source)
  }

  test("a compiler that replaces nothing, or nothing of this shader, gives the same text as one without it") {
    compiled()
    assert(sources.last == shader.source)
    compiled(new GlslReplacement("far", "float far;"))
    assert(sources.last == shader.source)
  }

  test("a mistake is told with the file of the program and the line of it") {
    val file = Files.createTempDirectory("shaders").nn.resolve("ближе 1.glsl").nn
    Files.writeString(file, "float near(Lamp lamp, float metres) { return 1.0; }\n\nfloat near(Lamp lamp) {\n  return power0f(lamp);\n}\n")
    assert(error(GlslReplacement.read("near.v2", file)).startsWith(s"${file.toString.replace('\\', '/')}:4: error: 'power0f'"))
    assert(error(new GlslReplacement("near.v2", "float near(Lamp lamp, float metres) { return 1.0; }\nfloat near(Lamp lamp) { return 1.0 }"))
      .startsWith("own near.v2:2: error: "))
  }

  test("a bracket left open, a comment or an #if is a mistake of the text that has it, not of what comes after") {
    assert(error(new GlslReplacement("near.v2", "float near(Lamp lamp, float metres) { return 1.0; }\nfloat near(Lamp lamp) {\n  return 1.0;\n\n"))
      .startsWith("own near.v2:4: error: "))
    for (open <- Seq("/* once", "#if 1")) {
      val message = error(new GlslReplacement("near.v2", s"float near(Lamp lamp, float metres) { return 1.0; }\nfloat near(Lamp lamp) { return 1.0; }\n$open\n"))
      assert(message.contains("own near.v2"))
    }
  }

  test("what others take and the text has not is named, as the head of the piece declares it") {
    def missing(declaration: String, name: String) = s"own $name: error: there is no `$declaration`, which `$name` gives"

    val one = error(new GlslReplacement("near.v2", "// near(Lamp lamp, float metres)\nfloat near(Lamp lamp) { return 1.0; }"))
    assert(one.linesIterator.next() == missing("float near(Lamp lamp, float metres)", "near.v2") && !one.contains("no `float near(Lamp lamp)`"))
    assert(one.contains("shader.comp:7: error: "))

    val otherTypes = error(new GlslReplacement("near.v2", "float near(Lamp lamp) { return 1.0; }\nfloat near(const in Lamp lamp, vec2 metres) { return 1.0; }"))
    assert(otherTypes.startsWith(missing("float near(Lamp lamp, float metres)", "near.v2")))

    val all = error(new GlslReplacement("base", "float power(Lamp lamp) { return 1.0; }")).linesIterator.take(3).toSeq
    assert(all == Seq("struct Beam", "const float full", "float powerOf(Lamp lamp)").map(missing(_, "base")))
    assert(error(new GlslReplacement("shader.comp", "layout(local_size_x = 1) in;")).startsWith(missing("void main()", "shader.comp")))
  }

  test("a mistake that shows in a text of the engine alone names the text of the program too") {
    val fields = "struct Beam { float metres; };\nconst float full = 1.0;\nfloat powerOf(const Lamp lamp) { return 1.0; }"
    val message = error(new GlslReplacement("base", fields, "shaders/base.glsl"))
    assert(message.startsWith("shader.comp:7: error: 'width'") && message.endsWith("\nin shader.comp, where there is shaders/base.glsl for `base`"))
  }

  test("a function may come out of a macro: only the compiler refuses a text") {
    compiled(new GlslReplacement("near.v2",
      "#define oneLamp Lamp lamp\nfloat near(oneLamp) { return 1.0; }\nfloat near(oneLamp, float metres) { return 1.0; }"))
  }

  test("the text of the engine may be called by the one in its place") {
    compiled(new GlslReplacement("near.v2", s"#define near engineNear\n${near.text}\n#undef near\n" +
      "float near(Lamp lamp) { return 2.0 * engineNear(lamp); }\nfloat near(Lamp lamp, float metres) { return engineNear(lamp, metres); }"))
  }

  test("two texts for one name are refused with the files of both") {
    val twice = ArraySeq(new GlslReplacement("lit", "", "a/lit.glsl"), new GlslReplacement("brdf", ""), new GlslReplacement("lit", "", "b/lit.glsl"))
    val message = intercept[IllegalArgumentException](new ReplacingCompiler(shaderc, twice)).getMessage
    assert(message == "`lit` is replaced by a/lit.glsl and by b/lit.glsl: only one can stand in its place")
  }

  test("a name that no shader has is told, once there are shaders") {
    val compiler = new ReplacingCompiler(shaderc, ArraySeq(new GlslReplacement("bse", ""), new GlslReplacement("base", base.text)))
    assert(compiler.unused.map(_.name) == Seq("bse", "base") && compiler.names.isEmpty)
    shader.compile(compiler, VulkanShaderStage.Compute)
    assert(compiler.unused.map(_.toString) == Seq("own bse for `bse`"))
    assert(compiler.names == Seq("base", "near.v2", "shader.comp"))
  }

  test("a file that is not there is named") {
    val file = Path.of("shaders", "lit.glsl")
    assert(intercept[java.nio.file.NoSuchFileException](GlslReplacement.read("lit", file)).getMessage.nn.contains(file.toString))
  }
}
