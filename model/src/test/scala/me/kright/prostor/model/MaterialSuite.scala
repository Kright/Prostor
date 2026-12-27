package me.kright.prostor.model

import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

class MaterialSuite extends AnyFunSuite {
  private val arena = Arena.ofAuto()

  test("uv are scaled, then turned from u to v, then moved: both examples of KHR_texture_transform") {
    val lowerLeftQuarterTurned = UvTransform(offset = Uv(0, 1), rotation = Math.PI / 2, scale = Uv(0.5, 0.5))
    assertClose(lowerLeftQuarterTurned(Uv(0, 0)), Uv(0, 1))
    assertClose(lowerLeftQuarterTurned(Uv(1, 0)), Uv(0, 1.5))
    assertClose(lowerLeftQuarterTurned(Uv(0, 1)), Uv(-0.5, 1))

    val upsideDown = UvTransform(offset = Uv(0, 1), scale = Uv(1, -1))
    assertClose(upsideDown(Uv(0.25, 0.25)), Uv(0.25, 0.75))
    assert(UvTransform.identity(Uv(3, 4)) == Uv(3, 4))
  }

  test("the levels of an image are as long as its size and format ask") {
    TexelImage("full chain", 5, 7, TexelFormat.Bc7, srgb = true, ArraySeq(allocate(64), allocate(16), allocate(16)))
    TexelImage("one level", 5, 7, TexelFormat.Rgba8, srgb = true, ArraySeq(allocate(140)))
    val pixel = TexelImage("narrow", 2, 1, TexelFormat.Rgba8, srgb = false, ArraySeq(allocate(8), allocate(4)))
    assert((pixel.levelWidth(1), pixel.levelHeight(1)) == (1, 1))

    refused("level 1: 32 bytes, Bc5 needs 16") {
      TexelImage("long", 5, 7, TexelFormat.Bc5, srgb = false, ArraySeq(allocate(64), allocate(32)))
    }
    refused("has 0 levels, not 1 to 3")(TexelImage("none", 5, 7, TexelFormat.Bc7, srgb = true, ArraySeq.empty[MemorySegment]))
    refused("has 2 levels, not 1 to 1")(TexelImage("many", 1, 1, TexelFormat.Rgba8, srgb = true, ArraySeq.fill(2)(allocate(4))))
    refused("is 0 × 7")(TexelImage("empty", 0, 7, TexelFormat.Rgba8, srgb = true, ArraySeq(allocate(0))))
    refused("on the heap") {
      TexelImage("heap", 1, 1, TexelFormat.Rgba8, srgb = true, ArraySeq(MemorySegment.ofArray(new Array[Byte](4)).nn))
    }
  }

  test("a raw image holds R, G, B, A of its rows from the top, and as many bytes as its size asks") {
    val image = RawImage("two rows", 2, 2)((x, y) => 0x40302010 + x + 0x100 * y)(using arena)
    assert(image.texels.toArray(JAVA_BYTE).toVector.map(_.toInt) ==
      Vector(0x30, 0x20, 0x10, 0x40, 0x30, 0x20, 0x11, 0x40, 0x30, 0x21, 0x10, 0x40, 0x30, 0x21, 0x11, 0x40))

    refused("12 bytes are not 2 × 2 texels")(new RawImage("short", 2, 2, allocate(12)))
    refused("is 0 × 2")(new RawImage("empty", 0, 2, allocate(0)))
    refused("on the heap")(new RawImage("heap", 1, 1, MemorySegment.ofArray(new Array[Byte](4)).nn))
  }

  test("a number out of its range is refused where it is written, by the name of the material") {
    def refusal(material: => Material): String = intercept[IllegalArgumentException](material).getMessage.nn
    val road = Material("road")
    val ofShares = ArraySeq[(String, Double => Material)](
      "opacity" -> (value => road.copy(opacity = value)),
      "transmission" -> (value => road.copy(transmission = value)),
      "metallic" -> (value => road.copy(metallic = value)),
      "roughness" -> (value => road.copy(roughness = value)),
      "diffuseRoughness" -> (value => road.copy(diffuseRoughness = value)),
      "specular" -> (value => road.copy(specular = value)),
      "diffuseTransmission" -> (value => road.copy(diffuseTransmission = value)),
      "diffuseTransmissionColor" -> (value => road.copy(diffuseTransmissionColor = LinearColor(1, value, 1))),
      "occlusionStrength" -> (value => road.copy(occlusionStrength = value)))
    for ((what, material) <- ofShares) {
      for (value <- ArraySeq(0.0, 1.0)) material(value)
      for (value <- ArraySeq(-0.1, 1.5, Double.NaN)) assert(refusal(material(value)) == s"material 'road': its $what is $value, not from 0 to 1")
    }

    road.copy(baseColor = LinearColor(0, 1.5, 0), emission = LinearColor(0, 1e30, 0))
    for (value <- ArraySeq(-0.1, 1e39, Double.NaN)) {
      val color = LinearColor(0, 0, value)
      assert(refusal(road.copy(baseColor = color)) == s"material 'road': its baseColor is $color, not 0 and more")
      assert(refusal(road.copy(emission = color)) == s"material 'road': its emission is $color, not 0 and more")
    }
    assert(refusal(road.copy(normalScale = Double.PositiveInfinity)) == "material 'road': its normalScale is Infinity, not a finite number")
  }

  private def allocate(bytes: Long): MemorySegment = arena.allocate(bytes)

  private def assertClose(actual: Uv, expected: Uv): Unit =
    assert(Math.abs(actual.u - expected.u) < 1e-15 && Math.abs(actual.v - expected.v) < 1e-15, s"$actual is not $expected")

  private def refused(message: String)(make: => Image): Unit = {
    val error = intercept[IllegalArgumentException](make)
    assert(error.getMessage.nn.contains(message))
  }
}
