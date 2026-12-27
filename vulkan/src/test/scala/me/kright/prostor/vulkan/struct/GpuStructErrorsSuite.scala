package me.kright.prostor.vulkan.struct

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.MemorySegment
import scala.compiletime.testing.{Error, typeCheckErrors}

final case class Holed(a: Float, cell: IVec3, b: Float)

class GpuStructErrorsSuite extends AnyFunSuite {
  test("a hole before a field names the field, the bytes and the ways out") {
    assertError(typeCheckErrors("final case class Lamp(colour: Pga3dVector, cell: IVec3) derives GpuStruct"),
      "Lamp.cell: ivec3 starts at a multiple of 16, so 4 bytes before it, at 12, would be a hidden hole. " +
        "Put 4 bytes of other fields there or a field of Pad[4]")
  }

  test("a hole at the end names the last field") {
    assertError(typeCheckErrors("final case class Lamp(cell: IVec3) derives GpuStruct"),
      "Lamp: its size is a multiple of 16, so 4 bytes after the last field, cell, at 12, would be a hidden hole. " +
        "Put 4 bytes of other fields there or a field of Pad[4]")
  }

  test("every hole is reported at once") {
    val errors = typeCheckErrors("final case class Lamp(a: Float, cell: IVec3, b: Float, address: GpuAddress[Int], c: Float) derives GpuStruct")
    assert(errors.size == 2, errors)
  }

  test("a hole between the elements of an array is an error, in an array of arrays too") {
    val between = "std430 would leave a hidden hole of 4 bytes after every element of"
    assertError(typeCheckErrors("final case class Lamp(cells: FixedArray[IVec3, 4]) derives GpuStruct"), s"Lamp.cells: $between ivec3[4]")
    assertError(typeCheckErrors("final case class Lamp(cells: FixedArray[FixedArray[IVec3, 2], 3]) derives GpuStruct"),
      s"Lamp.cells: $between ivec3[3][2]")
  }

  test("a case class that does not derive GpuStruct is not written, read or measured") {
    val noStruct = "me.kright.prostor.vulkan.struct.Holed has no GpuStruct: derive it"
    val holed = Holed(1, IVec3(1, 2, 3), 2)
    val segment = MemorySegment.NULL.nn
    assertError(typeCheckErrors("GpuStruct.sizeOf[Holed]"), noStruct)
    assertError(typeCheckErrors("GpuStruct.write(holed, segment, 0)"), noStruct)
    assertError(typeCheckErrors("GpuStruct.read[Holed](segment, 0)"), noStruct)
    assert(typeCheckErrors("new GpuArray[Holed](segment, 2)").nonEmpty)
  }

  test("16-bit indices have no GpuStruct") {
    assert(typeCheckErrors("GpuStruct[Short]").nonEmpty)
  }

  test("a type without a layout names the field and what to write") {
    assertError(typeCheckErrors("final case class Lamp(power: Double) derives GpuStruct"),
      "Lamp.power: a Double is a float on the card: write Float, and toFloat where the value is given")
    assertError(typeCheckErrors("final case class Lamp(pose: Pga3dMotor) derives GpuStruct"),
      "Lamp.pose: me.kright.gametools.pga3d.Pga3dMotor has no layout: a structure derives GpuStruct, " +
        "a vector is a case class of 2, 3 or 4 Double")
    assertError(typeCheckErrors("final case class Lamp(cells: GpuAddress[Holed]) derives GpuStruct"),
      "me.kright.prostor.vulkan.struct.Holed, behind an address, has no GpuStruct: derive it")
    assertError(typeCheckErrors("final case class Lamp(shades: GpuAddress[Pga3dVector]) derives GpuStruct"),
      "me.kright.gametools.pga3d.Pga3dVector, behind an address, has no GpuStruct: derive it, and put a vector, a matrix or a handle into " +
        "a structure of one field")
  }

  test("a field named by a word of GLSL is refused by its class and name") {
    for (word <- Seq("half", "sample", "filter", "sampler", "texture2DArray", "mat4", "input")) assert(GlslWords.has(word), word)
    for (name <- Seq("length", "distance", "texel", "samples", "matter", "color")) assert(!GlslWords.has(name), name)
    assertError(typeCheckErrors("final case class Sea(depth: Float, half: Float) derives GpuStruct"), "Sea.half: `half` is a word of GLSL, give the field another name")
    assertError(typeCheckErrors("final case class Sea(depth: Float, sample: GpuTexture) derives GpuStruct"), "Sea.sample: `sample` is a word of GLSL, give the field another name")
  }

  test("a structure inside itself is refused, through another one too") {
    assertError(typeCheckErrors("final case class Lamp(x: Float, next: Lamp) derives GpuStruct"), "holds itself, so it has no size")
    assertError(typeCheckErrors(
      """final case class Lamp(x: Float, shade: Shade) derives GpuStruct
        |final case class Shade(lamp: Lamp) derives GpuStruct""".stripMargin), "holds itself, so it has no size")
  }

  test("an array of nothing is refused") {
    assertError(typeCheckErrors("final case class Lamp(a: FixedArray[Float, 0]) derives GpuStruct"), "Lamp.a: an array of 0 elements")
    assertError(typeCheckErrors("final case class Lamp(a: FixedArray[Float, -2]) derives GpuStruct"), "Lamp.a: an array of -2 elements")
  }

  test("a second list of parameters is refused") {
    assertError(typeCheckErrors("final case class Lamp(x: Float)(val y: Float) derives GpuStruct"), "has a second list of parameters")
  }

  test("a method that does not know the type says that it must be inline") {
    assertError(typeCheckErrors("def put[T: GpuStruct](array: GpuArray[T], value: T): Unit = array(0) = value"),
      "T is not known here: make the method inline, up to where the type is known")
  }

  private def assertError(errors: List[Error], message: String): Unit = {
    assert(errors.exists(_.message.contains(message)), errors.map(_.message).mkString("\n"))
  }
}
