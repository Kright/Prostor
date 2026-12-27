package me.kright.prostor.gltf

import java.nio.charset.StandardCharsets.UTF_8

class GltfJsonSuite extends GltfSuite {
  private def triangle(): GltfBuilder = {
    val builder = GltfBuilder()
    builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 0, 1, 0, 0, 0, 1, 0))
    builder
  }

  private val rest = """"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0},"mode":4}]}]"""

  test("whole numbers may be written with a zero fraction or an exponent, as the specification allows") {
    val json = String(triangle().embedded(rest), UTF_8)
    for (asWritten <- Vector[String => String](digits => s"$digits.0", digits => s"${digits}e0", digits => s"$digits.00E+0")) {
      val model = read("(?<=[:\\[])[0-9]+(?=[,}\\]])".r.replaceAllIn(json, number => asWritten(number.matched.nn)))
      assert(corners(model.root.children(0).parts(0).mesh) == Vector(0, 0, 0, 1, 0, 0, 0, 1, 0))
    }
  }

  test("a number that is not whole or does not fit is refused") {
    for (wrong <- Vector("0.5", "2147483648", "-2147483649", "1e999", "\"0\"", "null")) {
      assert(refusal(GltfBuilder().json(s""""scenes":[{"nodes":[$wrong]}]""").getBytes(UTF_8)).startsWith("test.gltf: the JSON: "), wrong)
    }
    for (wrong <- Vector("0.5", "1e16", "1e999")) {
      assert(refusal(GltfBuilder().json(s""""buffers":[{"byteLength":$wrong}]""").getBytes(UTF_8)).startsWith("test.gltf: the JSON: "), wrong)
    }
  }

  test("a buffer of 6 MB is read from the URI that holds it") {
    val builder = triangle()
    builder.view(new Array[Byte](6_000_000))
    assert(read(builder.embedded(rest)).root.children.size == 1)
  }
}
