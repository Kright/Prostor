package me.kright.prostor.osm

import me.kright.prostor.model.{CellRange, WorldCell}
import me.kright.prostor.osm.source.*
import me.kright.prostor.region.*

import java.nio.file.{Files, Path}
import java.time.LocalDate
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A real place on the disk, ready to be laid out cell by cell, by as many threads as one likes: nothing here changes. [[OsmRegion.open]] makes it; the constructor is for a place without servers, as in a test.
 *
 * @param decks  all bridges that go through a cell
 * @param maps   the folder of [[GroundMapFile]]s, null if there is none
 * @param around the land around, null where nothing is known of it: the region stands alone */
final class OsmRegion(val place: Place, val store: RegionStore, override val heights: RegionHeights, decks: WorldCell => BridgeDecks = _ => BridgeDecks.none, walls: WorldCell => UsualWalls = _ => UsualWalls.none, maps: Path | Null = null,
                      around: RegionOverview | Null = null) extends Region {
  /** with the versions of all that goes into a cell or the land around, for the same map is understood better from time to time */
  override def key: String = s"${store.key} ${FeatureFile.version}-${CellReader.version}-${UsualWalls.version}-${RegionHeights.version}-${BridgeDecks.version}${if (around == null) " alone" else ""}"

  override def cells: CellRange = place.cells

  override def middle: GeoPoint = place.middle

  override def attribution: String = OsmRegion.attribution

  /** takes degrees to the metres of the region and back */
  def frame: GeoFrame = place.frame

  /** of the map, the oldest piece of it; null for a place that was cut before days were written down */
  def day: LocalDate | Null = store.day

  /** read and understood anew at each call */
  override def cell(at: WorldCell): RegionCell =
    new CellReader(walls(at), heights, decks(at), frame.toEarth(GroundPoint(at.middleX, at.middleZ))).read(at, featuresOf(at))

  private def featuresOf(at: WorldCell): MapFeatures = {
    val features = store.features(at)
    if (features != null) features else OsmRegion.nothing
  }

  override def isOpenSea(within: WorldCell): Boolean =
    if (within.side == RegionCell.side) store.isOpenSea(within)
    else within.cells(RegionCell.side).forall(cell => cells.contains(cell) && store.isOpenSea(cell))

  /** out of the file that [[OsmRegion.open]] has made, or of the cells */
  override def groundMap(square: WorldCell, along: Int): GroundMap = {
    val file = if (maps == null) null else new BlockFolder(maps).fileOf(CellBlock(square.ix, square.iz))
    if (file != null && Files.exists(file)) GroundMapFile.read(square, along, file)
    else GroundMap.of(this, square)(at => CellReader.groundOf(at, featuresOf(at), heights)).coarser(GroundMap.most / along)
  }

  /** The land around, to 10 km from the cells, for each square that touches it. */
  override def overview(of: WorldCell): RegionOverview | Null =
    if (around != null && of.west < around.east && of.east > around.west && of.north < around.south && of.south > around.north) around else null
}


object OsmRegion {
  /** what is to stand in the picture of any program that shows it */
  val attribution = "© OpenStreetMap contributors"

  /** What a program tells of the heights, on a page of its own or in its README: they are of many sources, by the "Terrain Tiles" of the open data of AWS. */
  val attributionOfHeights = "Heights: Terrain Tiles by Mapzen on AWS, of SRTM, 3DEP, EU-DEM and other sources: github.com/tilezen/joerd/blob/master/docs/attribution.md"

  /** km²; more than that is not fair to ask of a server of Overpass, and an extract is taken */
  val mostAsked = 25.0

  private val nothing = new MapFeatures(ArraySeq.empty, ArraySeq.empty, ArraySeq.empty)

  /** Fetches and cuts what is not on the disk yet, and waits for it: seconds to minutes the first time, nothing later. What was fetched for another place is taken as it is, however old: [[refresh]] fetches it anew.
   * Up to [[mostAsked]] a server of Overpass is asked, for more an extract of a city or a region is loaded and kept. What goes wrong is an [[OsmException]]; without a server of heights the place is level.
   *
   * @param cache a folder for all places
   * @param told  a line for a person on what goes on */
  def open(place: Place, cache: Path, told: String => Unit = _ => ()): OsmRegion =
    Using.resource(new MapServer(told))(new RegionOpener(RegionStore.of(place, cache), _, told).open())

  /** As [[open]], but with the map as it is today: what the disk has of the place is thrown away when the new is there. A place with a file of its own is opened as it is.
   * No other program should have it open meanwhile: its cells would go too. */
  def refresh(place: Place, cache: Path, told: String => Unit = _ => ()): OsmRegion =
    Using.resource(new MapServer(told))(refresh(place, cache, _, told))

  private[osm] def refresh(place: Place, cache: Path, server: MapServer, told: String => Unit): OsmRegion =
    if (place.file != null) new RegionOpener(RegionStore.of(place, cache), server, told).open() else {
      val region = new RegionOpener(RegionStore.anew(place, cache), server, told).open(isAnew = true)
      RegionStore.tidy(place, cache)
      region
    }
}
