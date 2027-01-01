package me.kright.prostor.osm.land

import me.kright.prostor.osm.source.{MapPiece, OverpassQuestion}
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** What is told of the land around a place: large things, and how many houses stand in some small boxes. Overpass is asked for it, and out of an extract it is taken. */
private[osm] object LandQuestion {
  private val natural = "natural" -> ArraySeq("water", "wood", "scrub", "heath", "grassland", "sand", "beach", "bare_rock", "scree", "wetland")
  private val landuse = "landuse" -> ArraySeq("industrial", "military", "railway", "forest", "farmland", "vineyard", "orchard", "meadow", "grass", "cemetery", "reservoir", "basin", "allotments", "recreation_ground")
  /** in the middle of a city each block is mapped alone */
  private val builtUp = "landuse" -> ArraySeq("residential", "commercial", "retail")
  private val leisure = "leisure" -> ArraySeq("park", "golf_course")
  private val coast = "natural" -> ArraySeq("coastline")
  private val rivers = "waterway" -> ArraySeq("river", "canal")

  private def roads(longest: Double): (String, ArraySeq[String]) =
    "highway" -> (if (longest < 40_000) ArraySeq("motorway", "trunk", "primary", "secondary") else ArraySeq("motorway", "trunk", "primary"))

  /** metres along the border of what is told */
  private def border(longest: Double): Long = (longest / 15).round

  /** four storeys and more, or 13 m */
  private val tall = "(way.h[\"building:levels\"~\"^([4-9]|[1-9][0-9])\"];way.h[height~\"^(1[3-9]|[2-9][0-9]|[1-9][0-9][0-9])\"];)"

  /** @param longest metres along the longer side of the box: the larger it is, the larger is what is asked for */
  def of(box: GeoBox, longest: Double, boxesOfHouses: ArraySeq[GeoBox]): String = {
    def like(tag: (String, ArraySeq[String])): String = s"\"${tag(0)}\"~\"^(${tag(1).mkString("|")})$$\""

    val around = s"(${box.degrees})"
    val areas = for (tag <- ArraySeq(natural, landuse, leisure); kind <- ArraySeq("way", "rel")) yield s"$kind[${like(tag)}]$around(if:length()>${border(longest)})"
    val blocks = ArraySeq("way", "rel").map(kind => s"$kind[${like(builtUp)}]$around(if:length()>${border(longest) / 4})")
    val lines = ArraySeq(coast, rivers, roads(longest)).map(tag => s"way[${like(tag)}]$around")
    val whole = ArraySeq("way", "rel").map(kind => s"$kind(pivot.a)[${like(natural)}]")
    val counts = boxesOfHouses.map(one => s"way[building](${one.degrees})->.h;.h out count;$tall;out count;")
    OverpassQuestion.of(box, areas ++ blocks ++ lines ++ whole, after = counts.mkString)
  }

  /** the same of a map that has everything */
  def largeOf(piece: MapPiece, longest: Double): MapPiece = {
    def isOf(tags: Map[String, String], wanted: (String, ArraySeq[String])*): Boolean = wanted.exists((key, values) => tags.get(key).exists(values.contains))

    def lengthOf(way: OsmWay | Null): Double = if (way == null) 0 else {
      val places = way.nodes.map(piece.place).collect { case place: GroundPoint => place }
      places.indices.drop(1).map(i => (places(i) - places(i - 1)).length).sum
    }

    def isLarge(tags: Map[String, String], length: => Double): Boolean =
      isOf(tags, natural, landuse, leisure) && length > border(longest) || isOf(tags, builtUp) && length > border(longest) / 4

    def members(relation: OsmRelation): ArraySeq[Long] = relation.members.filter(_.of.kind == OsmKind.Way).map(_.of.number)

    val relations = piece.relations.filter(relation => isLarge(relation.tags, members(relation).map(id => lengthOf(piece.way(id))).sum))
    val needed = mutable.LongMap.empty[Unit]
    for (relation <- relations; id <- members(relation)) needed(id) = ()
    val ways = piece.ways.filter(way => needed.contains(way.id) || isOf(way.tags, coast, rivers, roads(longest)) || isLarge(way.tags, lengthOf(way)))
    new MapPiece(piece.nodes, piece.far, spots = Array.empty, ways, relations)
  }
}
