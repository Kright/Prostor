package me.kright.prostor.osm

import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*

import java.nio.file.{Files, Path}
import java.util.zip.GZIPInputStream
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

/** A piece of the map as it was read, all of it in memory: some kilometres of a town. A later one of the same id takes the place of the earlier.
 *
 * @param box what it was asked for, if the file says so */
final class OsmMap(val nodes: ArraySeq[OsmNode], val ways: ArraySeq[OsmWay], val relations: ArraySeq[OsmRelation], val box: GeoBox | Null = null) {
  private val nodesById = mutable.LongMap.from(nodes.iterator.map(node => node.id -> node))
  private val waysById = mutable.LongMap.from(ways.iterator.map(way => way.id -> way))

  /** null if it is not in this piece */
  def node(id: Long): OsmNode | Null = nodesById.getOrNull(id)

  def way(id: Long): OsmWay | Null = waysById.getOrNull(id)

  /** what the file says, else around all nodes */
  def bounds: GeoBox = {
    val told = box
    if (told != null) told else {
      require(nodes.nonEmpty, "a map without a node lies nowhere")
      GeoBox.around(nodes.iterator.map(_.place))
    }
  }
}


object OsmMap {
  /** `.osm`, XML, or the JSON of Overpass, `.json`; either with `.gz` behind it */
  def read(file: Path): OsmMap = {
    val name = file.getFileName.toString
    Using.resource(Files.newInputStream(file).nn) { stream =>
      val content = if (name.endsWith(".gz")) new GZIPInputStream(stream, 1 << 16) else stream
      name.stripSuffix(".gz") match {
        case plain if plain.endsWith(".osm") || plain.endsWith(".xml") => OsmXml.read(content)
        case plain if plain.endsWith(".json") => OverpassJson.read(content)
        case _ => throw new OsmException(s"$file: a map is a file .osm, .xml or .json, or one of them with .gz behind")
      }
    }
  }
}
