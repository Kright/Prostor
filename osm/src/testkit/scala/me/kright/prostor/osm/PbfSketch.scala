package me.kright.prostor.osm

import java.io.{ByteArrayOutputStream, DataOutputStream}
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import java.util.zip.DeflaterOutputStream
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

/** Writes a small map as an extract, `.osm.pbf`, for tests. */
object PbfSketch {
  /** @param inBlock things in a block; packed and plain blocks go by turns */
  def write(map: OsmMap, file: Path, inBlock: Int = 50): Unit =
    Using.resource(new DataOutputStream(Files.newOutputStream(file))) { out =>
      val box = map.bounds
      val sides = new PbfMessage().signed(1, nano(box.west)).signed(2, nano(box.east)).signed(3, nano(box.north)).signed(4, nano(box.south))
      writeBlob(out, "OSMHeader", new PbfMessage().message(1, sides).text(4, "OsmSchema-V0.6").text(4, "DenseNodes"), isPacked = true)
      val blocks = map.nodes.sortBy(_.id).grouped(inBlock).map(nodes => block(words => new PbfMessage().message(2, dense(nodes, words)))) ++
        map.ways.sortBy(_.id).grouped(inBlock).map(ways => block(words => ways.foldLeft(new PbfMessage())((group, way) => group.message(3, wayOf(way, words))))) ++
        map.relations.sortBy(_.id).grouped(inBlock).map(relations => block(words => relations.foldLeft(new PbfMessage())((group, relation) => group.message(4, relationOf(relation, words)))))
      for ((one, i) <- blocks.zipWithIndex) writeBlob(out, "OSMData", one, isPacked = i % 2 == 0)
    }

  private def nano(radians: Double): Long = Math.round(Math.toDegrees(radians) * 1e9)

  private def writeBlob(out: DataOutputStream, kind: String, content: PbfMessage, isPacked: Boolean): Unit = {
    val bytes = content.bytes
    val blob = new PbfMessage()
    if (isPacked) {
      val packed = new ByteArrayOutputStream
      Using.resource(new DeflaterOutputStream(packed))(_.write(bytes))
      blob.whole(2, bytes.length).content(3, packed.toByteArray.nn)
    } else blob.content(1, bytes)
    val header = new PbfMessage().text(1, kind).whole(3, blob.bytes.length).bytes
    out.writeInt(header.length)
    out.write(header)
    out.write(blob.bytes)
  }

  private def block(group: mutable.LinkedHashMap[String, Int] => PbfMessage): PbfMessage = {
    // the first word is none, for a zero ends the tags of a node
    val words = mutable.LinkedHashMap("" -> 0)
    val inside = group(words)
    val table = words.keysIterator.foldLeft(new PbfMessage())(_.text(1, _))
    new PbfMessage().message(1, table).message(2, inside)
  }

  private def wordOf(word: String, words: mutable.LinkedHashMap[String, Int]): Long = words.getOrElseUpdate(word, words.size)

  private def dense(nodes: ArraySeq[OsmNode], words: mutable.LinkedHashMap[String, Int]): PbfMessage = {
    // 1e-7 degrees
    def steps(radians: Double): Long = Math.round(Math.toDegrees(radians) * 1e7)
    new PbfMessage().deltas(1, nodes.map(_.id)).deltas(8, nodes.map(node => steps(node.place.latitude))).deltas(9, nodes.map(node => steps(node.place.longitude)))
      .packed(10, nodes.flatMap(node => ArraySeq.from(node.tags).flatMap((key, value) => ArraySeq(wordOf(key, words), wordOf(value, words))) :+ 0L))
  }

  private def tagged(id: Long, tags: Map[String, String], words: mutable.LinkedHashMap[String, Int]): PbfMessage =
    new PbfMessage().whole(1, id).packed(2, ArraySeq.from(tags.keys).map(wordOf(_, words))).packed(3, ArraySeq.from(tags.values).map(wordOf(_, words)))

  private def wayOf(way: OsmWay, words: mutable.LinkedHashMap[String, Int]): PbfMessage = tagged(way.id, way.tags, words).deltas(8, way.nodes)

  private def relationOf(relation: OsmRelation, words: mutable.LinkedHashMap[String, Int]): PbfMessage =
    tagged(relation.id, relation.tags, words).packed(8, relation.members.map(member => wordOf(member.role, words))).deltas(9, relation.members.map(_.of.number)).packed(10, relation.members.map(_.of.kind.ordinal.toLong))
}


private final class PbfMessage {
  private val out = new ByteArrayOutputStream

  def bytes: Array[Byte] = out.toByteArray.nn

  def whole(field: Int, value: Long): PbfMessage = {
    varint(field << 3)
    varint(value)
    this
  }

  def signed(field: Int, value: Long): PbfMessage = whole(field, zigzag(value))

  def content(field: Int, value: Array[Byte]): PbfMessage = {
    varint(field << 3 | 2)
    varint(value.length)
    out.write(value)
    this
  }

  def text(field: Int, value: String): PbfMessage = content(field, value.getBytes(UTF_8).nn)

  def message(field: Int, value: PbfMessage): PbfMessage = content(field, value.bytes)

  def packed(field: Int, values: ArraySeq[Long]): PbfMessage = {
    val inside = new PbfMessage
    values.foreach(inside.varint)
    message(field, inside)
  }

  def deltas(field: Int, values: ArraySeq[Long]): PbfMessage = packed(field, values.indices.map(i => zigzag(values(i) - (if (i == 0) 0 else values(i - 1)))).to(ArraySeq))

  private def zigzag(value: Long): Long = (value << 1) ^ (value >> 63)

  private def varint(value: Long): Unit = {
    var left = value
    while ((left & ~0x7fL) != 0) {
      out.write((left & 0x7f | 0x80).toInt)
      left >>>= 7
    }
    out.write(left.toInt)
  }
}
