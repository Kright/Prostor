package me.kright.prostor.engine

import me.kright.prostor.importer.{MeshShapes, TestImages}

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.nio.file.{Files, Path}
import java.nio.{ByteBuffer, ByteOrder}
import scala.util.Using

/** A file of glTF with a hill of 4 m in 5 000 triangles, so in several versions, and an image of 512 texels a side beside it. */
object TestHillFile {
  private val cells = 50

  def write(file: Path): Path = {
    Files.createDirectories(file.getParent)
    Using.resource(Arena.ofShared()) { memory =>
      given Arena = memory
      val hill = MeshShapes.terrain(cells, minX = -2, minZ = -2, side = 4, (x, z) => 0.3 * MeshShapes.noisy(x, z))
      val (vertices, indices) = (hill.positions.size, hill.indices.size)
      val bytes = ByteBuffer.allocate(vertices * 20 + indices * 2).order(ByteOrder.LITTLE_ENDIAN)
      for (i <- 0 until vertices) bytes.putFloat(hill.positions.x(i).toFloat).putFloat(hill.positions.y(i).toFloat).putFloat(hill.positions.z(i).toFloat)
      for (i <- 0 until vertices) bytes.putFloat(hill.positions.x(i).toFloat / 4).putFloat(hill.positions.z(i).toFloat / 4)
      for (i <- 0 until indices) bytes.putShort(hill.indices(i).toShort)
      Files.write(file.resolveSibling("hill.bin"), bytes.array)

      Files.write(file.resolveSibling("hill.png"), TestImages.png("noise", TestImages.noise(512, 512, seed = 1)).bytes.toArray(JAVA_BYTE))
      Files.writeString(file,
        s"""{"asset": {"version": "2.0"}, "scenes": [{"nodes": [0, 1]}],
           |"nodes": [{"name": "near", "mesh": 0}, {"name": "far", "mesh": 0, "translation": [3, 0, 12], "scale": [2, 2, 2]}],
           |"meshes": [{"name": "hill", "primitives": [{"attributes": {"POSITION": 0, "TEXCOORD_0": 1}, "indices": 2, "material": 0}]}],
           |"materials": [{"name": "grass", "doubleSided": true, "pbrMetallicRoughness": {"baseColorTexture": {"index": 0}, "metallicFactor": 0}}],
           |"textures": [{"source": 0}], "images": [{"uri": "hill.png"}],
           |"accessors": [{"bufferView": 0, "componentType": 5126, "count": $vertices, "type": "VEC3", "min": [-2, -2, -2], "max": [2, 2, 2]},
           |  {"bufferView": 1, "componentType": 5126, "count": $vertices, "type": "VEC2"}, {"bufferView": 2, "componentType": 5123, "count": $indices, "type": "SCALAR"}],
           |"bufferViews": [{"buffer": 0, "byteLength": ${vertices * 12}}, {"buffer": 0, "byteOffset": ${vertices * 12}, "byteLength": ${vertices * 8}},
           |  {"buffer": 0, "byteOffset": ${vertices * 20}, "byteLength": ${indices * 2}}],
           |"buffers": [{"byteLength": ${bytes.capacity}, "uri": "hill.bin"}]}
           |""".stripMargin)
    }
  }
}
