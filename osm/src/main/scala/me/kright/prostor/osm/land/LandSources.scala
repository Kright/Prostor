package me.kright.prostor.osm.land

import me.kright.prostor.osm.source.*
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.time.LocalDate
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Where the land around a place comes from: an extract on the disk that has all of it, the answer that was given for a place near by, or a server of Overpass. */
private[osm] final class LandSources(store: RegionStore, server: MapServer, told: String => Unit) {
  private val place = store.place
  private val (cells, frame) = (place.cells, place.frame)
  private val answers = MapAnswers.ofLand(store.cache)
  private val own = boxAround(OverviewMaker.reach)

  def land: LandFeatures = {
    // who has asked for the map anew wants no older land around it
    val since = store.refreshedOn
    def isNew(day: LocalDate): Boolean = since == null || !day.isBefore(since)

    val (extracts, isLarge) = (new Extracts(store.cache.resolve("extracts").nn, server, told), LandSources.longestOf(own) > LandSources.mostAsked)
    val heights = OverviewMaker.tilesOf(store, server)
    val whole = extracts.here(cells.wider(Math.ceil(OverviewMaker.reach / RegionCell.side).toInt), frame, heights)
    // what lies beyond the extract of a large place stays untold: it is too much for a question
    val files = if (whole == null && isLarge) extracts.here(cells, frame, heights) else whole
    val extract = if (files == null) null else MapSource.of(files)
    val answer = answers.all.find(answer => fits(answer.box)).orNull
    if (extract != null && isNew(extract.day)) read(extract)
    else if (answer != null && isNew(answer.day)) read(answer)
    else if (isLarge) throw new OsmException(f"${LandSources.longestOf(own) / 1000}%.0f km are too much to ask a server for, and no extract that is here has them")
    else try {
      val asked = answers.today(boxAround(OverviewMaker.reach + LandSources.spare))
      server.fetch(LandQuestion.of(asked.box, LandSources.longestOf(asked.box), LandHomes.sites(asked.box, frame).map(LandHomes.boxAround(_, frame))), asked.file, what = "the land around", isSpare = true)
      read(asked)
    } catch {
      case _: OsmException if extract != null => read(extract)
      case _: OsmException if answer != null => read(answer)
    }
  }

  private def boxAround(metres: Double): GeoBox = frame.boxesAround(cells.west - metres, cells.north - metres, cells.east + metres, cells.south + metres)(0)

  /** It has all of the land, and is not of a place so large that only larger things were asked for. */
  private def fits(box: GeoBox): Boolean =
    GeoSquares.without(ArraySeq(own), box).isEmpty && LandSources.longestOf(box) < LandSources.longestOf(own) * 1.5

  private def read(answer: MapAnswer): LandFeatures = {
    val (map, counts) = OverpassJson.readCounted(answer.file)
    landOf(MapPiece.of(map, frame), LandHomes.sites(answer.box, frame), counts)
  }

  /** what a server would have told of it; within the place nothing is read */
  private def read(extract: MapSource): LandFeatures = {
    val reach = OverviewMaker.reach
    val (west, north, east, south) = (cells.west, cells.north, cells.east, cells.south)
    val around = frame.boxesAround(west - reach, north - reach, east + reach, north) ++ frame.boxesAround(west - reach, south, east + reach, south + reach) ++
      frame.boxesAround(west - reach, north, west, south) ++ frame.boxesAround(east, north, east + reach, south)
    val piece = Using.resource(new SideBySide(SideBySide.usualThreads))(extract.read(around, frame, _, told))
    val sites = LandHomes.sites(own, frame)
    landOf(LandQuestion.largeOf(piece, LandSources.longestOf(own)), sites, LandHomes.countsOf(piece, sites))
  }

  private def landOf(piece: MapPiece, sites: ArraySeq[GroundPoint], counts: ArraySeq[Int]): LandFeatures = {
    val shapes = new LandMaker(piece, cells)
    LandFeatures(shapes.areas, shapes.waters, shapes.roads, shapes.rivers, LandHomes.counted(sites, counts, shapes.areas, shapes.waters))
  }
}


private object LandSources {
  /** metres along the longer side; more is not fair to ask of a server of Overpass, though only large things are told */
  val mostAsked = 100_000.0

  /** metres that are asked for beyond the land, so that a place near by finds all of its own */
  val spare = 1000.0

  /** metres along the longer side */
  def longestOf(box: GeoBox): Double = Math.max(box.metres.wide, box.metres.high)
}
