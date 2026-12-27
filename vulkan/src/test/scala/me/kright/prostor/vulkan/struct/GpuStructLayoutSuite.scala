package me.kright.prostor.vulkan.struct

import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class GpuStructLayoutSuite extends AnyFunSuite with BeforeAndAfterAll {
  private val spirv = new SpirvStructs()

  override def afterAll(): Unit = spirv.close()

  private val structs = Seq[GpuStruct[?]](
    GpuStruct[ObjectRecord], GpuStruct[PointRecord], GpuStruct[Scalars], GpuStruct[Vectors], GpuStruct[Padded], GpuStruct[Matrices],
    GpuStruct[Nested], GpuStruct[NestedTwice], GpuStruct[Arrays], GpuStruct[Material], GpuStruct[CullPush], GpuStruct[TreeNode], GpuStruct[Roots],
    GpuStruct[Pair[Float]], GpuStruct[ForeignPush])

  for (struct <- structs) {
    test(s"shaderc lays ${struct.kind.glsl} out as it is written") {
      assertSameLayout(struct)
    }
  }

  test("shaderc lays out 500 random structures, holes and all, by the same rules") {
    val random = new Random(42)
    for (_ <- 0 until 500) {
      assertSameLayout(RandomStructs.next(random))
    }
  }

  test("the size of a record and the text of its struct are seen") {
    assert(GpuStruct[ObjectRecord].kind.size == 48)
    assert(GpuStruct.sizeOf[ObjectRecord] == 48)
    assert(GpuStruct[ObjectRecord].glsl ==
      """struct ObjectRecord {
        |  ivec3 cell;
        |  int mesh;
        |  vec3 offset;
        |  float radius;
        |  vec4 rotation;
        |};
        |""".stripMargin)
  }

  test("a struct inside several others is declared once, before them") {
    val glsl = GlslStructs.text(GpuStruct[NestedTwice], GpuStruct[Nested], GpuStruct[Range])
    val order = "struct (\\w+)".r.findAllMatchIn(glsl).map(_.group(1).nn).toSeq
    assert(order == Seq("Range", "PointRecord", "Nested", "NestedTwice"))
  }

  test("an address is read-only, an output is not; the shader reads and writes through them without 64-bit integers") {
    val glsl = GpuStruct[CullPush].glsl
    assert(glsl.contains(") readonly buffer PointRecordAt { PointRecord at[]; };"))
    assert(glsl.contains(") buffer RangeOut { Range at[]; };"))
    val int64 = 11
    assert(!spirv.capabilities(
      s"""#version 460
         |$glsl
         |layout(local_size_x = 64) in;
         |layout(push_constant) uniform Push { CullPush push; };
         |void main() {
         |  int i = int(gl_GlobalInvocationID.x);
         |  if (i >= push.total || push.points.at[i].radius < 0.0) return;
         |  push.ranges.at[atomicAdd(push.count.at[0], 1)] = Range(i, 1);
         |}
         |""".stripMargin).contains(int64))
  }

  test("a list whose nodes point to each other can be walked by a shader") {
    spirv.capabilities(
      s"""#version 460
         |${GpuStruct[Roots].glsl}
         |layout(push_constant) uniform Push { Roots push; };
         |layout(std430, binding = 0) buffer Result { float result; };
         |void main() { result = push.first.at[1].next.at[2].x + push.others[1].at[3].y; }
         |""".stripMargin)
  }

  test("an untyped address declares no block; the shader that knows the type turns it into a reference of its own") {
    val glsl = GpuStruct[ForeignPush].glsl
    assert(glsl == "struct ForeignPush {\n  int id;\n  uint pad;\n  uvec2 data;\n};\n")
    spirv.capabilities(
      s"""#version 460
         |#extension GL_EXT_buffer_reference_uvec2 : require
         |$glsl
         |layout(buffer_reference, std430, buffer_reference_align = 4) readonly buffer LevelAt { float at[]; };
         |layout(push_constant) uniform Push { ForeignPush push; };
         |layout(std430, binding = 0) buffer Result { float result; };
         |void main() { result = LevelAt(push.data).at[push.id]; }
         |""".stripMargin)
  }

  test("two structures of one name are refused with the places of both") {
    for (struct <- Seq[GpuStruct[?]](GpuStruct[BothItems], GpuStruct[BothItemAddresses])) {
      val message = intercept[IllegalArgumentException](struct.glsl).getMessage.nn
      assert(message.contains("me.kright.prostor.vulkan.struct.North.Item"), message)
      assert(message.contains("me.kright.prostor.vulkan.struct.South.Item"), message)
    }
    val message = intercept[IllegalArgumentException](GlslStructs.text(GpuStruct[Pair[Float]], GpuStruct[Pair[Int]])).getMessage.nn
    assert(message.contains("Float") && message.contains("Int"), message)
  }

  private def assertSameLayout(struct: GpuStruct[?]): Unit = {
    assert(spirv.reflect(struct.glsl, struct.kind.glsl) == SpirvStruct(struct.kind.size, fieldsOf(struct.kind, "", 0)), struct.glsl)
  }

  private def fieldsOf(kind: GpuKind, prefix: String, start: Int): Seq[SpirvField] = kind match {
    case GpuKind.Struct(_, _, members) => members.flatMap { member =>
      val path = prefix + member.name
      SpirvField(path, member.kind.glsl, start + member.offset, strideOf(member.kind)) +: fieldsOf(member.kind, s"$path.", start + member.offset)
    }
    case GpuKind.Repeated(element, _) => fieldsOf(element, prefix, start)
    case _ => Seq.empty
  }

  private def strideOf(kind: GpuKind): Int = kind match {
    case GpuKind.Repeated(_, length) => kind.size / length
    case GpuKind.Padding(bytes) if bytes > 4 => 4
    case _ => 0
  }
}
