package me.kright.prostor.osm.source

import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReaderException, JsonValueCodec, readFromArray}
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker}
import me.kright.prostor.model.CellRange
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.io.{Codec, Source}
import scala.util.Using

/** Ready extracts of OpenStreetMap: of 238 cities by BBBike, some 50 MB each, and of countries and their parts by Geofabrik. One that is loaded is kept until somebody deletes it.
 *
 * @param folder where they lie, by their names at the server */
private[osm] final class Extracts(folder: Path, server: MapServer, told: String => Unit) {
  private val list = folder.resolve("geofabrik.json").nn

  /** Those on the disk that have all of the cells, or all of the land in them, as few and as small as they are; no server of maps is asked.
   *
   * @return null if there are none, or none is known to have them */
  def here(cells: CellRange, frame: GeoFrame, heights: TerrainTiles): ArraySeq[Path] | Null = {
    val regions = if (Files.exists(list)) Extracts.regions(Files.readAllBytes(list).nn) else ArraySeq.empty[ExtractRegion]
    val found = Extracts.here(Extracts.pointsOf(cells, frame), Extracts.cities, regions, isHere, heights.isLand)
    if (found == null) null else taken(found).map(extract => folder.resolve(extract.file).nn)
  }

  /** What has all cells of a place, as few and as small as they are, from the server if it is not here; none for a place in the open sea.
   *
   * @param isAnew asks for each whether the server has a newer one */
  def fetch(place: Place, heights: TerrainTiles, isAnew: Boolean): ArraySeq[Path] = {
    lazy val regions: ArraySeq[ExtractRegion] = {
      if (isAnew || !Files.exists(list)) server.fetchList("https://download.geofabrik.de/index-v1.json", list)
      Extracts.regions(Files.readAllBytes(list).nn)
    }
    for (extract <- taken(Extracts.choose(Extracts.pointsOf(place.cells, place.frame), Extracts.cities, regions, isHere, heights.isLand))) yield {
      val file = folder.resolve(extract.file).nn
      if (isAnew || !isHere(extract)) server.fetchLarge(extract.address, file)
      file
    }
  }

  private def taken(choice: ExtractChoice): ArraySeq[Extract] = {
    for (extract <- choice.leftOut) told(s"${extract.file} is left out: ${choice.extracts.map(_.file).mkString(", ")} has all of the land here, by the heights")
    choice.extracts
  }

  private def isHere(extract: Extract): Boolean = Files.exists(folder.resolve(extract.file))
}


/** @param file its name in the cache */
private[osm] final case class Extract(address: String, file: String) derives CanEqual


/** @param leftOut have a point of the place as well, but none on land that `extracts` have not */
private[osm] final case class ExtractChoice(extracts: ArraySeq[Extract], leftOut: ArraySeq[Extract] = ArraySeq.empty)


private[osm] object Extracts {
  /** `bbbike.txt` has a line for each: name, west, south, east, north in degrees */
  lazy val cities: ArraySeq[ExtractRegion] =
    Using.resource(Source.fromInputStream(getClass.getResourceAsStream("bbbike.txt").nn)(using Codec.UTF8))(source => ArraySeq.from(source.getLines().map(_.split(' ')).map { words =>
      val (west, south, east, north) = (words(1).toDouble, words(2).toDouble, words(3).toDouble, words(4).toDouble)
      new ExtractRegion(s"https://download.bbbike.org/osm/bbbike/${words(0)}/${words(0)}.osm.pbf", ArraySeq(GroundShape.rectangle(west, south, east, north)))
    }))

  /** a net over a place, and over a large one so narrow that no land is missed */
  private def pointsOf(cells: CellRange, frame: GeoFrame): ArraySeq[GeoPoint] = {
    val steps = Math.max(4, Math.ceil(Math.max(cells.east - cells.west, cells.south - cells.north) / 15_000).toInt)
    for (i <- ArraySeq.from(0 to steps); k <- 0 to steps) yield frame.toEarth(GroundPoint(cells.west + (cells.east - cells.west) * i / steps, cells.north + (cells.south - cells.north) * k / steps))
  }

  /** Those that are here already and have all the points; null if there are none.
   *
   * @param regions all of them, or none if they are not known */
  def here(points: ArraySeq[GeoPoint], cities: ArraySeq[ExtractRegion], regions: ArraySeq[ExtractRegion], isHere: Extract => Boolean, isLand: GeoPoint => Boolean): ExtractChoice | Null = {
    val whole = (cities ++ regions).filter(region => isHere(region.extract) && points.forall(region.holds)).sortBy(_.size).headOption
    if (whole.nonEmpty) return ExtractChoice(whole.map(_.extract).to(ArraySeq))
    val choice = choose(points, cities, regions, isHere, isLand)
    if (choice.extracts.nonEmpty && choice.extracts.forall(isHere)) choice else null
  }

  /** One that has all the points: of those that are here already, or of cities, or of regions. Where a border goes through the place its regions are taken, unless one that has them all is no larger.
   * Outlines go far out into the sea, so if it takes several only the points on land count.
   *
   * @param regions is asked only when no city has them all
   * @param isLand  may fail with an [[OsmException]]: then all is land */
  def choose(points: ArraySeq[GeoPoint], cities: ArraySeq[ExtractRegion], regions: => ArraySeq[ExtractRegion], isHere: Extract => Boolean, isLand: GeoPoint => Boolean): ExtractChoice = {
    lazy val all = regions
    val ofAll = fewest(points, cities, all, isHere)
    val dry = if (ofAll.length < 2) points else try points.filter(isLand) catch { case _: OsmException => points }
    val chosen = if (dry.isEmpty || dry.length == points.length) ofAll else fewest(dry, cities, all, isHere)
    ExtractChoice(chosen, leftOut = ofAll.diff(chosen))
  }

  private def fewest(points: ArraySeq[GeoPoint], cities: ArraySeq[ExtractRegion], regions: => ArraySeq[ExtractRegion], isHere: Extract => Boolean): ArraySeq[Extract] = {
    def smallest(among: ArraySeq[ExtractRegion]): Option[ExtractRegion] = among.sortBy(region => (!isHere(region.extract), region.size)).headOption

    val city = smallest(cities.filter(city => points.forall(city.holds)))
    if (city.nonEmpty) city.map(_.extract).to(ArraySeq) else {
      val all = regions
      val alone = smallest(all.filter(region => points.forall(region.holds)))
      val beside = mutable.ArrayBuffer.empty[ExtractRegion]
      // a point that no region has lies in the sea
      for (point <- points if !beside.exists(_.holds(point))) beside ++= smallest(all.filter(_.holds(point)))
      val chosen = alone.filter(one => isHere(one.extract) || one.size <= beside.map(_.size).sum * 1.5).fold(ArraySeq.from(beside))(ArraySeq(_))
      chosen.map(_.extract)
    }
  }

  private val codec: JsonValueCodec[GeofabrikIndex] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(true))

  /** Those of the list with a file for all, but no continent: a point that only one of them has lies in the sea, and Europe is 34 GB. */
  def regions(json: Array[Byte]): ArraySeq[ExtractRegion] = {
    val index = try readFromArray(json)(using codec) catch {
      case e: JsonReaderException => throw new OsmException(s"the list of Geofabrik is not as it was: ${e.getMessage.nn.linesIterator.next()}", e)
    }
    val parted = index.features.flatMap(_.properties.parent).toSet
    def isContinent(region: GeofabrikProperties): Boolean = region.parent.isEmpty && parted.contains(region.id)
    for (feature <- index.features if !isContinent(feature.properties); shape <- feature.geometry; address <- feature.properties.urls.get("pbf")) yield {
      val polygons = shape.coordinates.map(_.map(_.map(point => GroundPoint(point(0), point(1)))))
      new ExtractRegion(address, polygons.flatMap(rings => GroundShape.ofRings(rings.head, rings.tail)))
    }
  }
}


/** @param shapes x is the longitude, z the latitude, in degrees */
private[osm] final class ExtractRegion(val address: String, shapes: ArraySeq[GroundShape]) {
  def extract: Extract = Extract(address, address.substring(address.lastIndexOf('/') + 1).nn)

  /** square degrees, to compare them by */
  val size: Double = shapes.map(shape => Math.abs(shape.area)).sum

  def holds(point: GeoPoint): Boolean = shapes.exists(_.contains(point.longitudeDegrees, point.latitudeDegrees))
}


private final case class GeofabrikIndex(features: ArraySeq[GeofabrikFeature])


private final case class GeofabrikFeature(properties: GeofabrikProperties, geometry: Option[GeofabrikShape] = None)


private final case class GeofabrikProperties(id: String, parent: Option[String] = None, urls: Map[String, String] = Map.empty)


private final case class GeofabrikShape(coordinates: ArraySeq[ArraySeq[ArraySeq[ArraySeq[Double]]]])
