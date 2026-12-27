package me.kright.prostor.editor

import me.kright.gametools.pga3d.Pga3dVector

import java.nio.file.{Files, Path}
import java.nio.{ByteBuffer, ByteOrder}
import java.util.Base64

/** A file of glTF with a red box that stands on zero, in the middle of it. */
private[editor] object TestBoxFile {
  private val triangles = Seq(0, 1, 3, 0, 3, 2, 4, 6, 7, 4, 7, 5, 0, 4, 5, 0, 5, 1, 2, 3, 7, 2, 7, 6, 0, 2, 6, 0, 6, 4, 1, 5, 7, 1, 7, 3)

  def write(file: Path, size: Pga3dVector): Path = {
    val (x, y, z) = (size.x / 2, size.y, size.z / 2)
    val bytes = ByteBuffer.allocate(8 * 12 + 36 * 2).order(ByteOrder.LITTLE_ENDIAN)
    for (cornerX <- Seq(-x, x); cornerY <- Seq(0.0, y); cornerZ <- Seq(-z, z)) bytes.putFloat(cornerX.toFloat).putFloat(cornerY.toFloat).putFloat(cornerZ.toFloat)
    triangles.foreach(corner => bytes.putShort(corner.toShort))
    Files.writeString(file,
      s"""{"asset": {"version": "2.0"}, "scenes": [{"nodes": [0]}], "nodes": [{"name": "box", "mesh": 0}],
         |"meshes": [{"name": "box", "primitives": [{"attributes": {"POSITION": 0}, "indices": 1, "material": 0}]}],
         |"materials": [{"name": "paint", "pbrMetallicRoughness": {"baseColorFactor": [0.8, 0.05, 0.05, 1], "metallicFactor": 0, "roughnessFactor": 0.9}}],
         |"accessors": [{"bufferView": 0, "componentType": 5126, "count": 8, "type": "VEC3", "min": [${-x}, 0, ${-z}], "max": [$x, $y, $z]},
         |  {"bufferView": 1, "componentType": 5123, "count": 36, "type": "SCALAR"}],
         |"bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": 96}, {"buffer": 0, "byteOffset": 96, "byteLength": 72}],
         |"buffers": [{"byteLength": 168, "uri": "data:application/octet-stream;base64,${Base64.getEncoder.encodeToString(bytes.array)}"}]}
         |""".stripMargin)
  }
}
