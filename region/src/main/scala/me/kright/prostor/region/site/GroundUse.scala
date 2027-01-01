package me.kright.prostor.region.site

import me.kright.prostor.region.*


/** What lies where in a cell and in its margin: by it things find a place that is free. Of a plan alone.
 *
 * @param step metres of a square: by half a metre a lamp finds its kerb, some 30 ms; by two a wood keeps out of a street, 1 ms */
final class GroundUse(plan: RegionCell, step: Double) {
  private val side = Math.ceil((RegionCell.side + 2 * RegionCell.margin) / step).toInt
  private val west = plan.square.west - RegionCell.margin
  private val north = plan.square.north - RegionCell.margin
  private val areas = new PointGrid(west + step / 2, north + step / 2, step, side, side)

  val houses: DistanceGrid = grid { grid =>
    for (house <- plan.buildings) grid.fill(house.shape)
    plan.housesBeside.foreach(grid.fill)
    for (row <- plan.rows if row.kind == RowKind.CityWall) line(grid, row.line, 1.5)
  }
  /** carriageways, and what is paved for cars */
  val roads: DistanceGrid = grid { grid =>
    for (street <- plan.streets if street.kind.isForCars && !street.isTunnel) line(grid, street.line, street.width / 2)
    for (area <- plan.areas if area.kind == AreaKind.Roadway || area.kind == AreaKind.Parking) grid.fill(area.shape)
  }
  /** those of [[GroundUse.isFast]] */
  val fastRoads: DistanceGrid = grid(grid => for (street <- plan.streets if GroundUse.isFast(street) && !street.isTunnel) line(grid, street.line, street.width / 2))
  /** ways for feet and wheels */
  val paths: DistanceGrid = grid { grid =>
    for (street <- plan.streets if !street.kind.isForCars && !street.isTunnel) line(grid, street.line, street.width / 2)
  }
  /** the middle of tracks, over which wires hang */
  val rails: DistanceGrid = grid { grid =>
    for (rail <- plan.rails if !rail.isTunnel) line(grid, rail.line, 0)
  }
  val water: DistanceGrid = grid(grid => for (water <- plan.waters) grid.fill(water.shape))
  /** what lies in rows: walls, fences and hedges */
  val rows: DistanceGrid = grid(grid => for (row <- plan.rows if row.kind != RowKind.Trees) line(grid, row.line, 0))

  // the largest first, so the one that lies on the others stays
  for (area <- plan.areas) areas.fill(area.shape, (area.kind.ordinal + 1).toByte)

  /** null where the map tells nothing */
  def areaAt(place: GroundPoint): AreaKind | Null = {
    val (column, row) = (Math.floor((place.x - west) / step).toInt, Math.floor((place.z - north) / step).toInt)
    val kind = if (column < 0 || row < 0 || column >= side || row >= side) 0 else areas(column, row).toInt
    if (kind == 0) null else AreaKind.fromOrdinal(kind - 1)
  }

  /** whether what is so wide stands on none of all this
   *
   * @param radius metres
   * @param toHouse metres that a wall has to be away */
  def isFree(place: GroundPoint, radius: Double, toHouse: Double): Boolean =
    houses.metres(place) > toHouse && roads.metres(place) > radius && paths.metres(place) > radius && water.metres(place) > radius + 0.5 && rails.metres(place) > radius + 1.6 && rows.metres(place) > radius

  private def grid(mark: DistanceGrid => Unit): DistanceGrid = {
    val made = new DistanceGrid(west, north, side, step)
    mark(made)
    made.spread()
  }

  private def line(grid: DistanceGrid, line: GroundLine, reach: Double): Unit =
    for (i <- 0 until line.points.size - 1) grid.line(line.points(i), line.points(i + 1), reach)
}


object GroundUse {
  /** whether they drive there as on a motorway, so that nothing is planted at the kerb */
  def isFast(street: Street): Boolean = street.kind == StreetKind.Motorway || street.kind == StreetKind.Trunk && (street.isMotorroad || street.speedLimit > 21)
}
