package me.kright.prostor.region.surface

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.*
import org.locationtech.jts.geom.Envelope

import scala.collection.immutable.ArraySeq

/** What [[RegionGround]] keeps of a cell.
 *
 * @param own    houses that stand in it
 * @param beside those of other cells that reach into it */
private[region] final class KnownCell(val floors: CellFloors, val walls: CellWalls, val own: ArraySeq[Building], beside: ArraySeq[Building]) {
  private val houses = own ++ beside
  private val shapes = houses.map(_.shape.toJts)

  /** on its wall, on its roof or in it; the smallest */
  def houseAt(place: Pga3dPoint, heights: RegionHeights): Building | Null = {
    val (at, eaves) = (Jts.coordinate(GroundPoint(place.x, place.z)), KnownCell.eaves)
    var found: Building | Null = null
    var least = Double.PositiveInfinity
    for (i <- FastRange(houses.length)) if (shapes(i).getEnvelopeInternal.nn.distance(new Envelope(at)) <= eaves) {
      val house = houses(i)
      val over = place.y - heights.land(house.foot.x, house.foot.z)
      if (house.shape.area < least && over > house.minHeight - 1.5 && over < house.height + 1.5 && shapes(i).isWithinDistance(Jts.factory.createPoint(at), eaves)) {
        found = house
        least = house.shape.area
      }
    }
    found
  }
}


private[region] object KnownCell {
  /** metres that a roof stands out over a wall */
  private inline val eaves = 0.6

  /** some tenths of a second
   *
   * @param housesOf those that stand in another cell */
  def of(region: Region, square: WorldCell, solids: RegionCell => ArraySeq[RegionSolid])(housesOf: WorldCell => ArraySeq[Building]): KnownCell = {
    val cell = region.cell(square)
    val surface = new CellSurface(cell, isNear = true)
    val beside = cellsBeside(region, cell).flatMap(housesOf).filter(house => isIn(cell, house.shape))
    new KnownCell(new CellFloors(square, cell.heights, surface), new WallFinder(cell, cell.buildings ++ beside, surface, solids(cell)).result, cell.buildings, beside)
  }

  /** those whose houses reach into this one */
  private def cellsBeside(region: Region, cell: RegionCell): ArraySeq[WorldCell] =
    cell.housesBeside.filter(isIn(cell, _)).map(shape => RegionCell.at(shape.middle)).distinct.filter(other => other != cell.square && region.cells.contains(other))

  private def isIn(cell: RegionCell, shape: GroundShape): Boolean =
    shape.toJts.getEnvelopeInternal.nn.intersects(new Envelope(cell.square.west, cell.square.east, cell.square.north, cell.square.south))
}
