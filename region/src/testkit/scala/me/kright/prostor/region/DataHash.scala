package me.kright.prostor.region

import me.kright.prostor.model.*

import java.lang.foreign.MemorySegment
import java.security.MessageDigest
import java.util.HexFormat

/** Plain data as words, with a hash for what is long: the same data give the same words in every run. */
object DataHash {
  def hash(text: String): String = PlainData.hash(text)

  def textOf(digest: MessageDigest): String = HexFormat.of.nn.formatHex(digest.digest).nn

  def of(node: Node): String = {
    val copies = node.copies
    s"${node.name} ${node.place} ${if (copies == null) "" else (0 until copies.size).map(copies(_)).mkString} ${node.parts.map(of).mkString} ${node.children.map(of).mkString}"
  }

  private def of(part: MeshPart): String = {
    val (mesh, digest) = (part.mesh, MessageDigest.getInstance("SHA-1").nn)
    def add(memory: MemorySegment): Unit = digest.update(memory.asByteBuffer)
    add(mesh.positions.memory)
    add(mesh.surface.memory)
    add(mesh.indices.memory)
    if (mesh.colors != null) add(mesh.colors.memory)
    s"${mesh.name} ${mesh.lods} ${part.limits} ${part.use} ${of(part.material)} ${textOf(digest)}"
  }

  /** all of a value of plain data: a picture in it by its texels */
  def of(value: Any): String = PlainData.text(value) {
    case map: Texture => s"${map.wrapU} ${map.wrapV} ${map.smooth} ${of(map.image)}"
    case image: RawImage =>
      val digest = MessageDigest.getInstance("SHA-1").nn
      digest.update(image.texels.asByteBuffer)
      s"${image.name} ${image.width} ${image.height} ${textOf(digest)}"
    case heights: GridHeights => s"${of(heights.beds)} ${of(heights.waters)} ${heights.waterLevel}"
    case map: HeightMap => s"${map.x} ${map.z} ${map.cell} ${(for (row <- 0 until map.rows; column <- 0 until map.columns) yield map.heights(row, column)).mkString(" ")}"
    case decks: BridgeDecks => decks.pieces.toVector.sortBy(_(0)).map((nodes, piece) => s"$nodes ${of(piece.points)}").mkString("; ")
  }
}
