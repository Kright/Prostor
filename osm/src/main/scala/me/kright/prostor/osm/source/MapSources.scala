package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.nio.file.Path
import java.time.LocalDate
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Where the map of a place comes from: what lies on the disk, whoever has fetched it for whatever place, and only for what is not there a server. */
private[osm] final class MapSources(cache: Path, server: MapServer, told: String => Unit) {
  private val extracts = new Extracts(cache.resolve("extracts").nn, server, told)
  private val answers = MapAnswers.ofMap(cache)

  /** An extract, or answers of Overpass if they are newer; null if a server has to be asked. */
  def here(place: Place): MapSource | Null = {
    val (files, told) = (extracts.here(place.cells, place.frame, TerrainTiles.of(place, cache, server)), answers.holding(MapSources.boxesOf(place)))
    val (whole, asked) = (if (files == null) null else MapSource.of(files), if (told == null) null else MapSource.of(told, "Overpass"))
    if (whole == null || asked != null && asked.day.isAfter(whole.day)) asked else whole
  }

  /** @param isAnew all of it is fetched, though it is here: that goes when the new is there */
  def fetch(place: Place, isAnew: Boolean): MapSource = {
    val known = if (isAnew) null else here(place)
    if (known != null) known
    else if (place.squareKilometres > OsmRegion.mostAsked) MapSource.of(extracts.fetch(place, TerrainTiles.of(place, cache, server), isAnew))
    else {
      val boxes = MapSources.boxesOf(place)
      val asked = boxes.flatMap(GeoSquares.missing(_, if (isAnew) ArraySeq.empty else answers.all.map(_.box)))
      for ((box, number) <- asked.zipWithIndex) {
        if (asked.length > 1) told(s"block ${number + 1} of ${asked.length}")
        server.fetch(OverpassQuestion.ofMap(box), answers.today(box).file, what = "a map")
      }
      if (isAnew) answers.tidy()
      MapSource.of((if (isAnew) asked.map(answers.today) else answers.holding(boxes).nn), "Overpass")
    }
  }
}


private[osm] object MapSources {
  /** so far around the cells that a part of a house on the border is there */
  def boxesOf(place: Place): ArraySeq[GeoBox] = {
    val (cells, far) = (place.cells, CellCutter.marginOfParts)
    place.frame.boxesAround(cells.west - far, cells.north - far, cells.east + far, cells.south + far)
  }
}


/** Files with all of a place, of one kind; none for the open sea.
 *
 * @param day  of the oldest of them
 * @param name for a person */
private[osm] final case class MapSource(extracts: ArraySeq[Path], answers: ArraySeq[MapAnswer], day: LocalDate, name: String) {
  /** @param boxes that an extract is read in; answers are taken whole */
  def read(boxes: ArraySeq[GeoBox], frame: GeoFrame, workers: SideBySide, told: String => Unit): MapPiece =
    if (answers.nonEmpty) MapPiece.of(MapAnswer.together(answers), frame)
    else MapPiece.together(extracts.map(extract => Using.resource(new PbfFile(extract))(new ExtractReader(_, frame, boxes, workers, told).read())).toArray)
}


private[osm] object MapSource {
  def of(extracts: ArraySeq[Path]): MapSource =
    MapSource(extracts, ArraySeq.empty, extracts.map(path => Using.resource(new PbfFile(path))(_.day)).minOption.getOrElse(LocalDate.now.nn), if (extracts.isEmpty) "the open sea" else extracts.map(_.getFileName).mkString(", "))

  def of(answers: ArraySeq[MapAnswer], name: String): MapSource = MapSource(ArraySeq.empty, answers, answers.map(_.day).min, name)

  /** a map that somebody has, of whatever kind */
  def ofFile(file: Path, place: Place): MapSource =
    if (file.toString.endsWith(".pbf")) of(ArraySeq(file)) else of(ArraySeq(MapAnswer(file, MapSources.boxesOf(place)(0), MapAnswers.dayOf(file))), file.getFileName.toString)
}
