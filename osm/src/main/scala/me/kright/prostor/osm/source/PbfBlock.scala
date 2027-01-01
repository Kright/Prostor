package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Unpacked: nodes, ways or relations, each asked for by a call that goes through all of it. */
private[osm] final class PbfBlock(content: Array[Byte]) {
  private val wordPlaces = mutable.ArrayBuffer.empty[Array[Byte]]
  private val groups = mutable.ArrayBuffer.empty[ProtobufReader]
  private var granularity = 100L
  private var (firstLatitude, firstLongitude) = (0L, 0L)

  {
    val block = new ProtobufReader(content, 0, content.length)
    while (block.next()) block.field match {
      case 1 =>
        val table = block.message()
        while (table.next()) if (table.field == 1) wordPlaces += table.content()
      case 2 => groups += block.message()
      case 17 => granularity = block.int64()
      case 19 => firstLatitude = block.int64()
      case 20 => firstLongitude = block.int64()
      case _ =>
    }
  }

  // most words of a block are never asked for
  private val words = new Array[String | Null](wordPlaces.length)

  /** @param take id, latitude and longitude in degrees, and the tags of the node, made only when asked for */
  def nodes(take: (Long, Double, Double, () => Map[String, String]) => Unit): Unit = each { (kind, message) =>
    if (kind == 1) oneNode(message, take) else if (kind == 2) denseNodes(message, take)
  }

  /** @param isWanted by the id and the nodes; the tags are not read of others. The array is used again */
  def ways(isWanted: (Long, Array[Long], Int) => Boolean)(take: OsmWay => Unit): Unit = {
    var refs = new Array[Long](2000)
    each { (kind, way) =>
      if (kind == 3) {
        var (id, count) = (0L, 0)
        var (keys, values) = (ProtobufReader.empty, ProtobufReader.empty)
        while (way.next()) way.field match {
          case 1 => id = way.int64()
          case 2 => keys = way.packed()
          case 3 => values = way.packed()
          case 8 =>
            val packed = way.packed()
            var node = 0L
            while (packed.hasMore) {
              node += packed.signedVarint()
              if (count == refs.length) refs = java.util.Arrays.copyOf(refs, count * 2).nn
              refs(count) = node
              count += 1
            }
          case _ =>
        }
        if (isWanted(id, refs, count)) take(OsmWay(id, ArraySeq.unsafeWrapArray(java.util.Arrays.copyOf(refs, count).nn), tagsOf(keys, values)))
      }
    }
  }

  /** @param isWanted by the tags */
  def relations(isWanted: Map[String, String] => Boolean)(take: OsmRelation => Unit): Unit = each { (kind, relation) =>
    if (kind == 4) {
      var id = 0L
      val none = ProtobufReader.empty
      var (keys, values, roles, members, kinds) = (none, none, none, none, none)
      while (relation.next()) relation.field match {
        case 1 => id = relation.int64()
        case 2 => keys = relation.packed()
        case 3 => values = relation.packed()
        case 8 => roles = relation.packed()
        case 9 => members = relation.packed()
        case 10 => kinds = relation.packed()
        case _ =>
      }
      val tags = tagsOf(keys, values)
      if (isWanted(tags)) {
        val all = ArraySeq.newBuilder[OsmMember]
        var member = 0L
        while (members.hasMore) {
          member += members.signedVarint()
          all += OsmMember(OsmId(OsmKind.fromOrdinal(kinds.varint().toInt), member), word(roles.varint().toInt))
        }
        take(OsmRelation(id, all.result(), tags))
      }
    }
  }

  private def each(take: (Int, ProtobufReader) => Unit): Unit =
    for (first <- groups; group = first.again) while (group.next()) if (group.field <= 4) take(group.field, group.message())

  private def oneNode(node: ProtobufReader, take: (Long, Double, Double, () => Map[String, String]) => Unit): Unit = {
    var (id, latitude, longitude) = (0L, 0L, 0L)
    var (keys, values) = (ProtobufReader.empty, ProtobufReader.empty)
    while (node.next()) node.field match {
      case 1 => id = node.sint64()
      case 2 => keys = node.packed()
      case 3 => values = node.packed()
      case 8 => latitude = node.sint64()
      case 9 => longitude = node.sint64()
      case _ =>
    }
    val (ofKeys, ofValues) = (keys, values)
    take(id, degrees(firstLatitude, latitude), degrees(firstLongitude, longitude), () => tagsOf(ofKeys, ofValues))
  }

  private def denseNodes(dense: ProtobufReader, take: (Long, Double, Double, () => Map[String, String]) => Unit): Unit = {
    val none = ProtobufReader.empty
    var (ids, latitudes, longitudes, tags) = (none, none, none, none)
    while (dense.next()) dense.field match {
      case 1 => ids = dense.packed()
      case 8 => latitudes = dense.packed()
      case 9 => longitudes = dense.packed()
      case 10 => tags = dense.packed()
      case _ =>
    }
    var (id, latitude, longitude) = (0L, 0L, 0L)
    // key and value by turns, a zero after those of each node
    val pairs = mutable.ArrayBuffer.empty[Int]
    while (ids.hasMore) {
      id += ids.signedVarint()
      latitude += latitudes.signedVarint()
      longitude += longitudes.signedVarint()
      pairs.clear()
      if (tags.hasMore) {
        var word = tags.varint().toInt
        while (word != 0) {
          pairs += word
          word = tags.varint().toInt
        }
      }
      take(id, degrees(firstLatitude, latitude), degrees(firstLongitude, longitude), () => pairs.grouped(2).map(pair => word(pair(0)) -> word(pair(1))).toMap)
    }
  }

  private def tagsOf(keys: ProtobufReader, values: ProtobufReader): Map[String, String] = {
    val tags = Map.newBuilder[String, String]
    while (keys.hasMore) tags += word(keys.varint().toInt) -> word(values.varint().toInt)
    tags.result()
  }

  private def word(i: Int): String = {
    val known = words(i)
    if (known != null) known else {
      val made = new String(wordPlaces(i), java.nio.charset.StandardCharsets.UTF_8)
      words(i) = made
      made
    }
  }

  private def degrees(first: Long, steps: Long): Double = (first + granularity * steps) * 1e-9
}
