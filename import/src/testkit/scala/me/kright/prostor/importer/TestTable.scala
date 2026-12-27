package me.kright.prostor.importer

import java.nio.file.{Files, Path}
import java.nio.{ByteBuffer, ByteOrder}
import scala.util.Using

/** A square of glTF whose positions and image lie in files beside it. */
object TestTable {
  def write(file: Path): Path = {
    Files.createDirectories(file.getParent)
    val bytes = ByteBuffer.allocate(4 * 12 + 4 * 8 + 6 * 2).order(ByteOrder.LITTLE_ENDIAN)
    for (x <- Seq(0f, 1f); z <- Seq(0f, 1f)) bytes.putFloat(x).putFloat(0.75f).putFloat(z)
    for (u <- Seq(0f, 1f); v <- Seq(0f, 1f)) bytes.putFloat(u).putFloat(v)
    Seq(0, 1, 2, 2, 1, 3).foreach(corner => bytes.putShort(corner.toShort))
    Files.write(file.resolveSibling("table.bin"), bytes.array)
    Using.resource(TestTable.getClass.getResourceAsStream("/images/palette8.png").nn)(Files.copy(_, file.resolveSibling("table.png")))
    Files.writeString(file,
      """{"asset": {"version": "2.0"}, "scenes": [{"nodes": [0]}], "nodes": [{"name": "table", "mesh": 0}],
        |"meshes": [{"name": "top", "primitives": [{"attributes": {"POSITION": 0, "TEXCOORD_0": 1}, "indices": 2, "material": 0}]}],
        |"materials": [{"name": "wood", "pbrMetallicRoughness": {"baseColorTexture": {"index": 0}, "roughnessFactor": 0.5}}],
        |"textures": [{"source": 0}], "images": [{"uri": "table.png"}],
        |"accessors": [{"bufferView": 0, "componentType": 5126, "count": 4, "type": "VEC3", "min": [0, 0.75, 0], "max": [1, 0.75, 1]},
        |  {"bufferView": 1, "componentType": 5126, "count": 4, "type": "VEC2"}, {"bufferView": 2, "componentType": 5123, "count": 6, "type": "SCALAR"}],
        |"bufferViews": [{"buffer": 0, "byteLength": 48}, {"buffer": 0, "byteOffset": 48, "byteLength": 32}, {"buffer": 0, "byteOffset": 80, "byteLength": 12}],
        |"buffers": [{"byteLength": 92, "uri": "table.bin"}], "extensionsUsed": ["TEST_ignored"]}
        |""".stripMargin)
  }

  /** other contents of the same length, which can still be read */
  def change(file: Path): Unit = {
    val bytes = Files.readAllBytes(file)
    file.getFileName.toString match {
      case "table.gltf" => Files.writeString(file, new String(bytes, "UTF-8").replace("0.5}", "0.6}"))
      case "table.bin" => Files.write(file, bytes.updated(48, 1.toByte))
      case _ =>
        val firstColour = new String(bytes, "ISO-8859-1").indexOf("PLTE") + 4
        Files.write(file, bytes.updated(firstColour, (bytes(firstColour) ^ 0x40).toByte))
    }
  }
}
