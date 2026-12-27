package me.kright.prostor.vulkan

import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.struct.{GpuStruct, Matrices, RandomStructs}
import org.lwjgl.util.spvc.Spv.{SpvOpMemberName, SpvOpName}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_INT
import scala.util.Random

class StructComparisonSuite extends AnyFunSuite with BeforeAndAfterAll {
  private val glsl = new ShadercCompiler

  override def afterAll(): Unit = glsl.close()

  test("500 random structures are the same in the shader made of their text, and another kind of one field is seen in each") {
    val random = new Random(42)
    for (_ <- 0 until 500) {
      val struct = RandomStructs.next(random)
      val push = RandomStructs.pushOf(struct)
      val reflection = reflectionOf(push.glsl, "Root", "Outer row = push.rows.at[1];")
      reflection.requirePushOf(push)
      intercept[IllegalArgumentException](reflection.requirePushOf(RandomStructs.pushOf(RandomStructs.withOtherField(struct, random))))
    }
  }

  test("each kind of difference is named by the path to it") {
    val push = GpuStruct[ParticlePush]
    val differences = Seq[(String => String, String)](
      (_.replace("float scale", "float size"), "the fields of ParticlePush are particles, seen, total, scale, in the shader particles, seen, total, size"),
      (_.replace("  float scale;\n", ""), "the fields of ParticlePush are particles, seen, total, scale, in the shader particles, seen, total"),
      (_.replace("float scale", "int scale"), "ParticlePush.scale is `float` and `int` in the shader"),
      (_.replace("float scale", "vec2 scale"), "ParticlePush.scale is at the byte 20 and at 24 in the shader"),
      (_.replace("float[4] weights", "float[5] weights"), "ParticlePush.particles.at[].weights is `float[4]` and `float[5]` in the shader"),
      (_.replace("float[4] weights", "vec4 weights"), "ParticlePush.particles.at[].weights is `float[4]` and `vec4` in the shader"),
      (_.replace("vec3 sum", "ivec3 sum"), "ParticlePush.seen.at[].sum is `vec3` and `ivec3` in the shader"),
      (_.replace("float[4] weights;", "float[4] weights; vec4 more;"),
        "the fields of ParticlePush.particles.at[] are cell, id, place, radius, weights, in the shader cell, id, place, radius, weights, more"),
      (_.replace("readonly buffer ParticleAt", "buffer ParticleAt"), "ParticlePush.particles is a GpuAddress and ParticleAt is not readonly in the shader"),
      (_.replace(" buffer SeenOut", " readonly buffer SeenOut"), "ParticlePush.seen is a GpuOutput and SeenOut is readonly in the shader"),
      (_.replace("Particle at[];", "Particle all[];"), "ParticlePush.particles is the address of `buffer { Particle at[]; }` and of `ParticleAt` in the shader"),
      (_.replace("ParticleAt particles", "uvec2 particles"), "ParticlePush.particles is `ParticleAt` and `uvec2` in the shader"),
    )
    for ((change, difference) <- differences) {
      val changed = change(push.glsl)
      assert(changed != push.glsl)
      val refused = intercept[IllegalArgumentException](reflectionOf(changed, "ParticlePush", "ParticlePush copy = push;").requirePushOf(push))
      assert(refused.getMessage == s"test/program: test.comp: ParticlePush is not what the shader takes, $difference. " +
        "Put GpuStruct[ParticlePush].glsl into its text")
    }
  }

  test("a matrix kept by rows and the wider steps of std140 are refused") {
    val matrices = RandomStructs.pushOf(GpuStruct[Matrices])
    val byRows = reflectionOf(matrices.glsl.replace("std430,", "std430, row_major,"), "Root", "Matrices m = push.rows.at[0];")
    assert(intercept[IllegalArgumentException](byRows.requirePushOf(matrices)).getMessage.contains("Root.rows.at[].toClip is row_major in the shader"))

    val records = RandomStructs.pushOf(GpuStruct[TestRecord])
    val wide = reflectionOf(records.glsl.replace("std430,", "std140,"), "Root", "TestRecord r = push.rows.at[0];")
    assert(intercept[IllegalArgumentException](wide.requirePushOf(records)).getMessage.contains("an element of Root.rows takes 12 bytes and 16 in the shader"))
  }

  test("a shader whose names were stripped is refused at the push, not misread") {
    val stripped = new VulkanReflection("test/program", withoutNames(shaderOf(GpuStruct[ParticlePush].glsl, "ParticlePush", "ParticlePush copy = push;")))
    assert(intercept[IllegalArgumentException](stripped.requirePushOf(GpuStruct[ParticlePush])).getMessage.contains(
      "the fields of ParticlePush are particles, seen, total, scale, in the shader field 0 without a name, field 1 without a name"))
  }

  private def withoutNames(spirv: VulkanSpirv): VulkanSpirv = {
    val words = spirv.words.toArray(JAVA_INT)
    val headerWords = 5
    val instructions = Iterator.iterate(headerWords)(i => i + (words(i) >>> 16)).takeWhile(_ < words.length)
    val kept = instructions.filterNot(i => Set(SpvOpName, SpvOpMemberName).contains(words(i) & 0xffff)).flatMap(i => words.slice(i, i + (words(i) >>> 16)))
    new VulkanSpirv(spirv.stage, spirv.name, Arena.ofAuto().allocateFrom(JAVA_INT, (words.take(headerWords) ++ kept)*))
  }

  private def reflectionOf(structs: String, push: String, main: String): VulkanReflection = {
    new VulkanReflection("test/program", shaderOf(structs, push, main))
  }

  private def shaderOf(structs: String, push: String, main: String): VulkanSpirv = {
    val text =
      s"""#version 460
         |$structs
         |layout(push_constant) uniform Push { $push push; };
         |void main() { $main }
         |""".stripMargin
    glsl.compile(VulkanShaderStage.Compute, text, "test.comp")
  }
}
