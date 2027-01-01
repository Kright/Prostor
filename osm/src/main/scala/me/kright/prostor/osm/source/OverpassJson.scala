package me.kright.prostor.osm.source

import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReaderException, JsonValueCodec, readFromStream}
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker}
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.io.InputStream
import java.nio.file.{Files, Path}
import java.util.zip.GZIPInputStream
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What Overpass answers to `[out:json]`. */
private[osm] object OverpassJson {
  private val codec: JsonValueCodec[OverpassAnswer] =
    JsonCodecMaker.make(CodecMakerConfig.withMapMaxInsertNumber(100_000).withSkipUnexpectedFields(true))

  /** @param stream is not closed */
  def read(stream: InputStream): OsmMap = mapOf(answerOf(stream))

  private def answerOf(stream: InputStream): OverpassAnswer = {
    val answer = try readFromStream(stream)(using codec) catch {
      case e: JsonReaderException => throw new OsmException(s"no JSON of Overpass: ${e.getMessage.nn.linesIterator.next()}", e)
    }
    // so it tells, with a good status, that it gave up on the way
    if (answer.remark.contains("error")) throw new OsmException(s"Overpass: ${answer.remark}")
    answer
  }

  private def mapOf(answer: OverpassAnswer): OsmMap = {
    val nodes = ArraySeq.newBuilder[OsmNode]
    val ways = ArraySeq.newBuilder[OsmWay]
    val relations = ArraySeq.newBuilder[OsmRelation]
    for (one <- answer.elements) one.`type` match {
      case "node" => nodes += OsmNode(one.id, GeoPoint(Math.toRadians(one.lat), Math.toRadians(one.lon)), one.tags)
      case "way" => ways += OsmWay(one.id, ArraySeq.unsafeWrapArray(one.nodes), one.tags)
      case "relation" => relations += OsmRelation(one.id, one.members.map(member => OsmMember(OsmId(kindOf(member.`type`), member.ref), member.role)), one.tags)
      case _ =>
    }
    new OsmMap(nodes.result(), ways.result(), relations.result())
  }

  /** and what `out count` tells, in its order */
  def readCounted(file: Path): (OsmMap, ArraySeq[Int]) = {
    val answer = Using.resource(new GZIPInputStream(Files.newInputStream(file), 1 << 16))(answerOf)
    (mapOf(answer), answer.elements.filter(_.`type` == "count").map(_.tags.getOrElse("total", "0").toInt))
  }

  private def kindOf(name: String): OsmKind = name match {
    case "node" => OsmKind.Node
    case "way" => OsmKind.Way
    case "relation" => OsmKind.Relation
    case other => throw new OsmException(s"Overpass: a member of the kind $other")
  }
}


private final case class OverpassAnswer(elements: ArraySeq[OverpassElement], remark: String = "")


private final case class OverpassElement(`type`: String, id: Long, lat: Double = 0, lon: Double = 0, nodes: Array[Long] = OverpassElement.none, members: ArraySeq[OverpassMember] = ArraySeq.empty, tags: Map[String, String] = Map.empty)


private object OverpassElement {
  val none: Array[Long] = new Array(0)
}


private final case class OverpassMember(`type`: String, ref: Long, role: String)
