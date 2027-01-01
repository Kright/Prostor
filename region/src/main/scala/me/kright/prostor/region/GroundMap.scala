package me.kright.prostor.region

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.WorldCell

/** What lies in a square of a region, by points, as one sees it from above: for who is so far away that its cells are too many. The first point is half a step from the corner in the north-west.
 *
 * @param along  points along a side
 * @param things by rows: numbers of [[RegionGroundKind]], [[GroundMap.roof]] or [[GroundMap.wideRoof]] where a house stands, [[GroundMap.unknown]] beyond the region */
final class GroundMap(val square: WorldCell, val along: Int, val things: Array[Byte]) {
  val step: Double = square.side / along

  /** of the nearest point; for a place in the square */
  def at(x: Double, z: Double): Byte =
    things(Math.clamp(((z - square.north) / step).toLong, 0, along - 1) * along + Math.clamp(((x - square.west) / step).toLong, 0, along - 1))

  /** each `times`-th point */
  def coarser(times: Int): GroundMap = {
    val (fewer, first) = (along / times, times / 2)
    val kept = new Array[Byte](fewer * fewer)
    for (row <- FastRange(fewer); column <- FastRange(fewer)) kept(row * fewer + column) = things((row * times + first) * along + column * times + first)
    new GroundMap(square, fewer, kept)
  }
}


object GroundMap {
  /** metres, and points along it: one is as wide as the lane of a street */
  val side: Double = 4000
  val most: Int = 1024
  val roof: Byte = 100
  /** of a hall or a block of flats */
  val wideRoof: Byte = 101
  val unknown: Byte = 102
  /** It goes up when the same cells give another map: `RegionVersionSuite`. */
  val version = 1
  private val cells = (side / RegionCell.side).toInt
  private val ofCell = most / cells
  /** m² */
  private inline val leastOfWide = 600.0

  /** Out of the cells of the square, each asked once.
   *
   * @param cell of the region, or as much of it as has areas, waters, ways and footprints */
  def of(region: Region, square: WorldCell)(cell: WorldCell => RegionCell): GroundMap = {
    require(square.side == side, s"a map of the ground is $side m wide, not ${square.side}")
    val things = new Array[Byte](most * most)
    java.util.Arrays.fill(things, unknown)
    for (row <- FastRange(cells); column <- FastRange(cells)) {
      val at = WorldCell(square.ix * cells + column, square.iz * cells + row, RegionCell.side)
      if (region.cells.contains(at)) {
        val points = if (region.isOpenSea(at)) null else pointsOf(cell(at))
        for (i <- FastRange(ofCell)) {
          val to = (row * ofCell + i) * most + column * ofCell
          if (points == null) java.util.Arrays.fill(things, to, to + ofCell, codeOf(RegionGroundKind.Water)) else System.arraycopy(points.values, i * ofCell, things, to, ofCell)
        }
      }
    }
    new GroundMap(square, most, things)
  }

  /** What lies on what is as in a [[GroundPlan]], but for corners and pavements up to the houses. */
  private def pointsOf(cell: RegionCell): PointGrid = {
    val step = RegionCell.side / ofCell
    val points = new PointGrid(cell.square.west + step / 2, cell.square.north + step / 2, step, ofCell, ofCell)
    def draw(street: Street, width: Double, kind: RegionGroundKind): Unit = points.draw(street.line, width, codeOf(kind))

    java.util.Arrays.fill(points.values, codeOf(RegionGroundKind.Yard))
    val areas = for (area <- cell.areas if !GroundPlan.isBridge(area); case kind: RegionGroundKind <- Some(RegionGroundKind.of(area.kind))) yield (area, codeOf(kind))
    for ((area, kind) <- areas if !GroundPlan.isPaved(area)) points.fill(area.shape, kind)
    val streets = cell.streets.filterNot(_.isTunnel)
    val (ways, roads) = streets.partition(street => !street.kind.isForCars && street.kind != StreetKind.Pedestrian)
    for (way <- ways if way.width > 2.5 && way.kind != StreetKind.Crossing && way.kind != StreetKind.Sidewalk) draw(way, way.width, if (way.surface == StreetSurface.Dirt) RegionGroundKind.BareGround else RegionGroundKind.Path)
    for (road <- roads if road.sidewalk == StreetSides.Both) draw(road, road.width + 2 * GroundPlan.pavementWidth(road), RegionGroundKind.Pavement)
    for (water <- cell.waters) points.fill(water.shape, codeOf(RegionGroundKind.of(water.kind)))
    for ((area, kind) <- areas if GroundPlan.isPaved(area)) points.fill(area.shape, kind)
    for (rail <- cell.rails if !rail.isPaved && !rail.isTunnel) points.draw(rail.line, GroundPlan.trackBed, codeOf(RegionGroundKind.TrackBed))
    // the main ones last: they are seen the farthest
    for (road <- roads.sortBy(-_.kind.ordinal)) draw(road, road.width,
      if (!GroundPlan.isRoad(road)) RegionGroundKind.SharedWay else if (road.surface == StreetSurface.Dirt || road.surface == StreetSurface.Gravel) RegionGroundKind.Path else RegionGroundKind.Roadway)
    for (house <- cell.footprints) points.fill(house, if (house.area > leastOfWide) wideRoof else roof)
    points
  }

  private def codeOf(kind: RegionGroundKind): Byte = kind.ordinal.toByte
}
