package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.region.ground.{Outlines, PolygonIndex, StreetFinder}
import org.locationtech.jts.geom.prep.PreparedGeometryFactory
import org.locationtech.jts.geom.{Envelope, LineString, Polygon}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** All of the ground of a cell, each place of it once: carriageways with round corners, pavements up to the houses, squares, green, water.
 *
 * @param streets  those of the cell that lie on it, and `rails`: not in a tunnel, nor on a bridge if it is not the ground of that
 * @param pieces   of the ground, whose neighbours have their vertices in common
 * @param uses     of each region of it
 * @param surfaces of each region of it, where that is paved
 * @param built    by which a yard is a court or a garden
 * @param under    of each region the number of the deck over it, -1 for none
 * @param failed   steps that JTS could not do: something there is simpler than it should be */
final class GroundPlan(val cell: RegionCell, val streets: ArraySeq[Street], val rails: ArraySeq[Rail], val pieces: GroundPartition, val uses: Array[RegionGroundKind], val surfaces: Array[StreetSurface], val built: BuiltShare, val under: Array[Int], val failed: Int)


object GroundPlan {
  /** @param isCoarse for who looks from afar: main borders alone, corners hardly round
   * @param decks    that hang over it */
  def of(cell: RegionCell, isCoarse: Boolean = false, decks: ArraySeq[BridgeDeck] = ArraySeq.empty): GroundPlan =
    new GroundPlanner(cell, cell.streets.filter(street => isOnGround(street) && !cell.decks.carries(street)), cell.rails.filter(rail => !rail.isBridge && !rail.isTunnel), cell.heights.land, isCoarse, decks, deck = null).result

  /** The surface of a bridge in the same way; all around it is [[RegionGroundKind.Open]]. */
  def of(deck: BridgeDeck, isCoarse: Boolean): GroundPlan = {
    val bare = new RegionCell(deck.cell.square, deck.cell.heights, deck.cell.decks, streets = deck.streets, rails = deck.rails)
    new GroundPlanner(bare, deck.streets, deck.rails, deck.height, isCoarse, ArraySeq.empty, deck).result
  }

  /** a street in the ground itself, and not over or under it */
  def isOnGround(street: Street): Boolean = !street.isBridge && !street.isTunnel

  /** the deck of a bridge, told as an area */
  def isBridge(area: RegionArea): Boolean = area.kind == AreaKind.Bridge || area.isBridge

  /** it lies over a water that is told there too: a quay, a pier */
  private[region] def isPaved(area: RegionArea): Boolean = area.kind match {
    case AreaKind.Square | AreaKind.Parking | AreaKind.Pier | AreaKind.Roadway => true
    case _ => false
  }

  /** metres of broken stone across a track */
  private[region] inline val trackBed = 3.6

  /** a carriageway with a kerb */
  def isRoad(street: Street): Boolean = street.kind.isForCars && street.kind != StreetKind.LivingStreet

  private[region] def usualSurface(area: AreaKind): StreetSurface = area match {
    case AreaKind.Playground => StreetSurface.Sand
    case AreaKind.Industrial => StreetSurface.Asphalt
    case AreaKind.Construction => StreetSurface.Dirt
    case AreaKind.Railway => StreetSurface.Gravel
    case _ => StreetSurface.Grass
  }

  /** metres of the pavement that belongs to a street */
  def pavementWidth(street: Street): Double = street.kind match {
    case StreetKind.Primary | StreetKind.Trunk | StreetKind.Motorway => 3.5
    case StreetKind.Secondary => 3
    case StreetKind.Tertiary => 2.6
    case _ => 2
  }
}


/** @param streets those of the cell that lie here, and `rails`
 * @param ground  height at x, z
 * @param deck    null for the ground itself */
private final class GroundPlanner(cell: RegionCell, streets: ArraySeq[Street], rails: ArraySeq[Rail], ground: (Double, Double) => Double, isCoarse: Boolean, decks: ArraySeq[BridgeDeck], deck: BridgeDeck | Null) {
  import GroundPlan.{isBridge, isPaved, isRoad, pavementWidth, trackBed}

  private val built = new BuiltShare(cell)
  private val outlines = new Outlines(roundness = if (isCoarse) 1 else 5)
  private val (withKerb, others) = streets.partition(isRoad)
  private val (shared, narrow) = others.partition(street => street.kind == StreetKind.LivingStreet || street.kind == StreetKind.Pedestrian)
  private val paths = narrow.filter(street => street.kind != StreetKind.Crossing && (!isCoarse || street.width > 2.5))

  private val roadAreas = cell.areas.filter(area => area.kind == AreaKind.Roadway && !isBridge(area) && !isOnDeck(area)).map(_.shape.toJts)
  private val roads: ArraySeq[Polygon] = roadsWithCorners()
  private val sharedWays: ArraySeq[Polygon] = {
    val bands = outlines.bands(widths(shared), 0)
    if (isCoarse) bands else outlines.closed(bands, 1.5)
  }
  private val trackBeds: ArraySeq[Polygon] = outlines.bands(rails.filter(!_.isPaved).map(rail => (rail.line, trackBed)), 0)
  private val pathBands: ArraySeq[(Street, ArraySeq[Polygon])] = paths.filter(_.kind != StreetKind.Sidewalk).map(path => (path, outlines.bands(ArraySeq((path.line, path.width)), 0)))
  private val pavements: ArraySeq[Polygon] = pavementsToHouses()
  /** the largest first */
  private val areas = cell.areas.filter(area => RegionGroundKind.of(area.kind) != null && area.kind != AreaKind.Roadway && !isBridge(area) && !isOnDeck(area))

  def result: GroundPlan = {
    val waters = cell.waters.map(_.shape.toJts)
    val covers = roads ++ sharedWays ++ trackBeds ++ pathBands.flatMap(_(1)) ++ pavements ++ areas.map(_.shape.toJts) ++ waters
    val surfaceBorders = if (isCoarse) ArraySeq.empty[Polygon] else streets.filter(street => street.kind.isForCars && street.surface != StreetSurface.Asphalt).groupBy(_.surface).toVector.sortBy(_(0).ordinal)
      .flatMap((_, alike) => outlines.bands(widths(alike), 0, isRound = false))
    val rings = (covers.iterator ++ surfaceBorders ++ decks.flatMap(_.outlines) ++ (if (deck == null) ArraySeq.empty[Polygon] else deck.outlines)).flatMap(Outlines.rings).map(Jts.points(_: LineString)).map(closedRing)
      ++ (if (deck == null) ArraySeq.empty[FlatArray[GroundPoint]] else deck.stations(new Envelope(cell.square.west - 10, cell.square.east + 10, cell.square.north - 10, cell.square.south + 10)))
    val pieces = GroundPartition.of(cell.square, rings, if (deck == null) bendingPlaces else ArraySeq.empty[GroundPoint], isBent)

    val (ofRoads, ofShared, ofTracks, ofPavements) = (new PolygonIndex(roads), new PolygonIndex(sharedWays), new PolygonIndex(trackBeds), new PolygonIndex(pavements))
    val ofAreas = new PolygonIndex(areas.map(_.shape.toJts))
    val ofWaters = new PolygonIndex(waters)
    val ofPaths = new PolygonIndex(pathBands.flatMap(_(1)))
    val pathOf = pathBands.flatMap((path, bands) => bands.map(_ => path))
    val (roadAt, sharedAt) = (new StreetFinder(withKerb, reach = 14), new StreetFinder(shared, reach = 4))
    val count = pieces.samples.size
    val uses = new Array[RegionGroundKind](count)
    val surfaces = new Array[StreetSurface](count)
    def put(region: Int, use: RegionGroundKind, surface: StreetSurface): Unit = {
      uses(region) = use
      surfaces(region) = surface
    }

    for (region <- FastRange(count)) {
      val at = pieces.samples(region)
      if (deck != null && !deck.contains(at.x, at.z)) put(region, RegionGroundKind.Open, StreetSurface.Asphalt)
      else if (ofRoads.contains(at.x, at.z)) {
        val street = roadAt.at(at)
        put(region, RegionGroundKind.Roadway, if (street == null) StreetSurface.Asphalt else street.surface)
      } else if (ofTracks.contains(at.x, at.z)) put(region, RegionGroundKind.TrackBed, StreetSurface.Gravel)
      else if (ofShared.contains(at.x, at.z)) {
        val street = sharedAt.at(at)
        put(region, RegionGroundKind.SharedWay, if (street == null) StreetSurface.PavingStones else street.surface)
      } else {
        val area = ofAreas.last(at.x, at.z)
        val ofArea: RegionGroundKind | Null = if (area < 0) null else RegionGroundKind.of(areas(area).kind)
        val path = ofPaths.last(at.x, at.z)
        if (area >= 0 && isPaved(areas(area))) put(region, ofArea.nn, areas(area).surfaceOr(if (areas(area).kind == AreaKind.Parking) StreetSurface.Asphalt else StreetSurface.PavingStones))
        else if (ofWaters.contains(at.x, at.z)) put(region, RegionGroundKind.of(cell.waters(ofWaters.last(at.x, at.z)).kind), StreetSurface.Sand)
        else if (ofPavements.contains(at.x, at.z)) put(region, RegionGroundKind.Pavement, StreetSurface.PavingStones)
        else if (path >= 0) {
          val street = pathOf(path)
          put(region, if (street.kind == StreetKind.Cycleway) RegionGroundKind.Cycleway else if (street.kind == StreetKind.Steps) RegionGroundKind.Steps else RegionGroundKind.Path, street.surface)
        } else if (ofArea != null) put(region, ofArea, areas(area).surfaceOr(GroundPlan.usualSurface(areas(area).kind)))
        else if (deck != null) put(region, if (rails.nonEmpty && streets.isEmpty) RegionGroundKind.TrackBed else RegionGroundKind.Pavement, if (rails.nonEmpty && streets.isEmpty) StreetSurface.Gravel else StreetSurface.PavingStones)
        else put(region, RegionGroundKind.Yard, StreetSurface.Gravel)
      }
    }
    val under = Array.tabulate(count)(region => decks.indexWhere(_.contains(pieces.samples(region).x, pieces.samples(region).z)))
    if (!isCoarse && deck == null) paveStrips(pieces, uses, surfaces)
    new GroundPlan(cell, streets, rails, pieces, uses, surfaces, built, under, outlines.failed + pieces.broken)
  }

  /** What is left between a kerb and a pavement or the water is no garden in a town, but pavement; in a suburb it is a verge. */
  private def paveStrips(pieces: GroundPartition, uses: Array[RegionGroundKind], surfaces: Array[StreetSurface]): Unit = {
    val besideWalks = new Array[Boolean](uses.length)
    val lengths = new Array[Double](uses.length)
    for (corner <- FastRange(pieces.corners.length)) {
      val (other, region) = (pieces.across(corner), pieces.regions(corner / 3))
      if (other >= 0 && uses(region) == RegionGroundKind.Yard && region != pieces.regions(other / 3)) {
        lengths(region) += (pieces.points(pieces.corners(corner)) - pieces.points(pieces.corners(pieces.next(corner)))).length
        val beside = uses(pieces.regions(other / 3))
        if (beside == RegionGroundKind.Roadway || beside == RegionGroundKind.Pavement || beside == RegionGroundKind.SharedWay) besideWalks(region) = true
      }
    }
    for (region <- uses.indices if besideWalks(region)) {
      val at = pieces.samples(region)
      val width = 2 * pieces.sizes(region) / lengths(region)
      if (built.at(at.x, at.z) * 14 > width) {
        uses(region) = RegionGroundKind.Pavement
        surfaces(region) = StreetSurface.PavingStones
      }
    }
  }

  /** the paving of a bridge that the map has as an area of its own, over the water */
  private def isOnDeck(area: RegionArea): Boolean = decks.nonEmpty && area.layer > 0 && {
    val within = area.shape.toJts.getInteriorPoint.nn
    decks.exists(_.contains(within.getX, within.getY))
  }

  private def widths(streets: ArraySeq[Street]): ArraySeq[(GroundLine, Double)] = streets.map(street => (street.line, street.width))

  /** Corners of main streets have 5 m, of others 2.5. What closing fills between two carriageways side by side is no corner but an island, and stays. */
  private def roadsWithCorners(): ArraySeq[Polygon] = {
    if (isCoarse) return outlines.union(outlines.bands(widths(withKerb.filter(_.kind != StreetKind.Service)), 0) ++ roadAreas)
    val main = withKerb.filter(_.kind != StreetKind.Service)
    val wide = outlines.bands(widths(withKerb), 1) ++ roadAreas.map(_.buffer(1)).collect { case polygon: Polygon => polygon }
    val bare = outlines.closed(outlines.union(wide), 1, widened = 1)
    def corners(bands: ArraySeq[(GroundLine, Double)], radius: Double): ArraySeq[Polygon] = {
      val filled = outlines.closed(outlines.bands(bands, radius), radius, widened = radius)
      outlines.difference(filled, bare).filter(_.getArea < 3 * radius * radius)
    }
    // a hair wider, so that no slit is left between a corner and its street
    val filled = (corners(widths(main), 5) ++ corners(widths(withKerb), 2.5)).flatMap(corner => Outlines.polygons(corner.buffer(0.02).nn))
    val turning = deadEnds(main).map(end => Jts.factory.createPoint(Jts.coordinate(end)).nn.buffer(5.5, 5)).collect { case polygon: Polygon => polygon }
    outlines.union(bare ++ filled ++ turning)
  }

  /** where a street ends and a car has room to turn */
  private def deadEnds(main: ArraySeq[Street]): ArraySeq[GroundPoint] = {
    val count = mutable.LongMap.empty[Int]
    for (street <- cell.streets if street.kind.isForCars; node <- street.nodes) count(node) = count.getOrElse(node, 0) + 1
    val houses = new PolygonIndex(cell.footprints.map(_.toJts))
    for {
      street <- main if street.kind == StreetKind.Residential && street.line.length > 40 && street.width < 9
      (node, place) <- ArraySeq((street.nodes.head, street.line.points(0)), (street.nodes.last, street.line.points(street.line.points.size - 1)))
      if count(node) == 1 && (0 until 8).forall(i => { val at = place + GroundPoint.ofCompass(i * Math.PI / 4) * 6.5; !houses.contains(at.x, at.z) })
    } yield place
  }

  /** Beside streets as the map tells it; what is narrow between them, kerbs and houses is pavement too, before a large house up to 5.5 m, before a small one 4 m: there is a garden. */
  private def pavementsToHouses(): ArraySeq[Polygon] = {
    val both = withKerb.filter(_.sidewalk == StreetSides.Both).map(street => (street.line, street.width + 2 * pavementWidth(street)))
    if (isCoarse) return outlines.bands(both, 0)
    val own = paths.filter(_.kind == StreetKind.Sidewalk).map(path => (path.line, path.width))
    val oneSided = withKerb.filter(street => street.sidewalk == StreetSides.Left || street.sidewalk == StreetSides.Right)
      .flatMap(street => outlines.side(street.line, street.width / 2 + pavementWidth(street), isRight = street.sidewalk == StreetSides.Right))
    val paved = outlines.bands(both ++ own, 0) ++ oneSided
    if (paved.isEmpty) return paved
    val walked = outlines.union(paved ++ roads ++ sharedWays)
    val index = new PlaceIndex(walked.map(PreparedGeometryFactory.prepare(_).nn))(_.getGeometry.nn.getEnvelopeInternal.nn)
    val beside = cell.footprints.map(house => if (house.area > 500) outlines.grown(house.toJts, 1.5) else house.toJts).filter { house =>
      val box = house.getEnvelopeInternal.nn
      box.expandBy(4)
      val around = Jts.factory.toGeometry(box)
      index.near(box).exists(_.intersects(around))
    }
    outlines.closed(walked ++ beside, 2, isRound = false)
  }

  private def closedRing(ring: FlatArray[GroundPoint]): FlatArray[GroundPoint] = {
    if (ring.size > 1 && ring(0) == ring(ring.size - 1)) return ring
    val whole = FlatArray[GroundPoint](ring.size + 1)
    System.arraycopy(ring.array, 0, whole.array, 0, ring.size * 2)
    whole(ring.size) = ring(0)
    whole
  }

  private val most = if (isCoarse) 0.4 else 0.04

  private def isBent(from: GroundPoint, to: GroundPoint): Boolean = {
    def off(share: Double): Double = {
      val at = from + (to - from) * share
      Math.abs(ground(at.x, at.z) - ground(from.x, from.z) * (1 - share) - ground(to.x, to.z) * share)
    }
    off(0.5) > most || (to - from).length > 24 && (off(0.25) > most || off(0.75) > most)
  }

  /** corners of squares that are halved until the ground in them is flat; of the smallest, 7.8 m, as fine as heights are */
  private def bendingPlaces: Iterator[GroundPoint] = {
    val places = mutable.LinkedHashSet.empty[GroundPoint]
    val (west, north) = (cell.square.west, cell.square.north)
    def halve(x: Double, z: Double, side: Double): Unit = {
      val corners = Vector(GroundPoint(x, z), GroundPoint(x + side, z), GroundPoint(x + side, z + side), GroundPoint(x, z + side))
      val isFlat = side < 8 || !(isBent(corners(0), corners(1)) || isBent(corners(1), corners(2)) || isBent(corners(2), corners(3)) || isBent(corners(3), corners(0)) || isBent(corners(0), corners(2)) || isBent(corners(1), corners(3)))
      if (isFlat && side < 200) places ++= corners else {
        val half = side / 2
        for (right <- 0 to 1; down <- 0 to 1) halve(x + right * half, z + down * half, half)
      }
    }
    halve(west, north, RegionCell.side)
    places.iterator
  }
}
