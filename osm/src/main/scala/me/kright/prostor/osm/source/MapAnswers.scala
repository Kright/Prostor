package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.nio.file.{Files, Path}
import java.time.{LocalDate, ZoneId}
import scala.collection.immutable.ArraySeq
import scala.jdk.StreamConverters.*
import scala.util.Using

/** The answers of Overpass of one kind, for all places: each is a file whose name is its box, west, south, east, north, and the day when it was asked. */
private[osm] final class MapAnswers(folder: Path) {
  /** the newest first, and of a day the largest */
  def all: ArraySeq[MapAnswer] = {
    val named = for (case MapAnswers.name(west: String, south: String, east: String, north: String, day: String) <- MapAnswers.namesIn(folder))
      yield MapAnswer(folder.resolve(s"$west,$south,$east,$north $day.json.gz").nn, GeoBox.ofDegrees(south = south.toDouble, west = west.toDouble, north = north.toDouble, east = east.toDouble), LocalDate.parse(day).nn)
    named.sortBy(answer => (-answer.day.toEpochDay, -(answer.box.north - answer.box.south) * (answer.box.east - answer.box.west)))
  }

  /** What has all of the boxes, the newest there are.
   *
   * @return null if something of them was never asked for */
  def holding(boxes: ArraySeq[GeoBox]): ArraySeq[MapAnswer] | Null = {
    val chosen = ArraySeq.newBuilder[MapAnswer]
    val left = all.foldLeft(boxes) { (left, answer) =>
      val after = GeoSquares.without(left, answer.box)
      if (after != left) chosen += answer
      after
    }
    if (left.isEmpty) chosen.result() else null
  }

  /** where that lies, or will, that is asked for today */
  def today(box: GeoBox): MapAnswer = {
    val sides = ArraySeq(box.west, box.south, box.east, box.north).map(side => java.math.BigDecimal.valueOf(Math.rint(Math.toDegrees(side) * 1e5) / 1e5).nn.stripTrailingZeros.nn.toPlainString)
    val day = LocalDate.now.nn
    MapAnswer(folder.resolve(s"${sides.mkString(",")} $day.json.gz").nn, box, day)
  }

  /** Throws away what newer answers have all of. */
  def tidy(): Unit = {
    val known = all
    for (answer <- known if known.filter(_.day.isAfter(answer.day)).map(_.box).foldLeft(ArraySeq(answer.box))(GeoSquares.without).isEmpty) Files.deleteIfExists(answer.file)
  }
}


private[osm] object MapAnswers {
  private val name = """(-?[\d.]+),(-?[\d.]+),(-?[\d.]+),(-?[\d.]+) (\d{4}-\d\d-\d\d)\.json\.gz""".r

  def ofMap(cache: Path): MapAnswers = new MapAnswers(cache.resolve("fetched").resolve("map"))

  def ofLand(cache: Path): MapAnswers = new MapAnswers(cache.resolve("fetched").resolve("land"))

  def dayOf(file: Path): LocalDate = LocalDate.ofInstant(Files.getLastModifiedTime(file).toInstant, ZoneId.systemDefault).nn

  private def namesIn(folder: Path): ArraySeq[String] =
    if (Files.isDirectory(folder)) Using.resource(Files.list(folder).nn)(_.toScala(ArraySeq)).map(_.getFileName.toString).sorted else ArraySeq.empty
}
