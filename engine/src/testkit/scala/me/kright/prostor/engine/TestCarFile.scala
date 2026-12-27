package me.kright.prostor.engine

import java.nio.file.{Files, Path}
import java.nio.{ByteBuffer, ByteOrder}
import java.util.Base64

/** A file of glTF with a red body, a metre and a half of a box above zero, and a blue wheel to the left of it, 2.5 m from its middle. */
object TestCarFile {
  private val corners = for (x <- Seq(-0.5f, 0.5f); y <- Seq(-0.5f, 0.5f); z <- Seq(-0.5f, 0.5f)) yield Seq(x, y, z)
  private val triangles = Seq(0, 1, 3, 0, 3, 2, 4, 6, 7, 4, 7, 5, 0, 4, 5, 0, 5, 1, 2, 3, 7, 2, 7, 6, 0, 2, 6, 0, 6, 4, 1, 5, 7, 1, 7, 3)

  def write(file: Path): Path = {
    val bytes = ByteBuffer.allocate(8 * 12 + 36 * 2).order(ByteOrder.LITTLE_ENDIAN)
    corners.flatten.foreach(bytes.putFloat(_))
    triangles.foreach(corner => bytes.putShort(corner.toShort))
    Files.createDirectories(file.getParent)
    Files.writeString(file,
      s"""{"asset": {"version": "2.0"}, "scenes": [{"nodes": [0]}],
         |"nodes": [{"name": "car", "children": [1, 2]},
         |  {"name": "body", "mesh": 0, "translation": [0, 0.75, 0], "scale": [1.5, 1.5, 1.5]},
         |  {"name": "wheel_fl", "mesh": 1, "translation": [2.5, 0.75, 0]}],
         |"meshes": [{"name": "body", "primitives": [{"attributes": {"POSITION": 0}, "indices": 1, "material": 0}]},
         |  {"name": "wheel", "primitives": [{"attributes": {"POSITION": 0}, "indices": 1, "material": 1}]}],
         |"materials": [{"name": "paint", "pbrMetallicRoughness": {"baseColorFactor": [0.8, 0.04, 0.04, 1], "metallicFactor": 0}},
         |  {"name": "rubber", "pbrMetallicRoughness": {"baseColorFactor": [0.04, 0.04, 0.8, 1], "metallicFactor": 0}}],
         |"accessors": [{"bufferView": 0, "componentType": 5126, "count": 8, "type": "VEC3", "min": [-0.5, -0.5, -0.5], "max": [0.5, 0.5, 0.5]},
         |  {"bufferView": 1, "componentType": 5123, "count": 36, "type": "SCALAR"}],
         |"bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": 96}, {"buffer": 0, "byteOffset": 96, "byteLength": 72}],
         |"buffers": [{"byteLength": 168, "uri": "data:application/octet-stream;base64,${Base64.getEncoder.encodeToString(bytes.array)}"}],
         |"extensionsUsed": ["TEST_ignored"]}
         |""".stripMargin)
  }
}
