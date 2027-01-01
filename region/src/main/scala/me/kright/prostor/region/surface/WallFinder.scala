package me.kright.prostor.region.surface

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.region.*
import me.kright.prostor.region.ground.{Outlines, PolygonIndex}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Finds what of a cell lets nobody through: walls of houses, walls and fences along lines, rails, piers and sides of bridges.
 *
 * @param houses of this cell and those of others that reach into it
 * @param solids of whoever has more */
private[region] final class WallFinder(cell: RegionCell, houses: ArraySeq[Building], surface: CellSurface, solids: ArraySeq[RegionSolid]) {
  import WallFinder.*

  private val found = ArrayBuffer.empty[RegionWall]
  private val standing = houses.filter(house => house.minHeight < headroom && house.kind != BuildingKind.Canopy)
  private val shapes = standing.map(_.shape.toJts)
  private val index = new PolygonIndex(shapes)

  addHouses()
  StandingRow.of(cell).foreach(addRow)
  surface.bridges.foreach(found ++= _.walls)

  def result: CellWalls = new CellWalls(cell.square, FlatArray.from(found), FlatArray.from(solids))

  /** As one mass: between two that touch there is no wall. */
  private def addHouses(): Unit =
    for (shape <- new Outlines(roundness = 1).union(shapes).flatMap(GroundShape.of(_)); ring <- shape.rings; i <- FastRange(ring.size)) {
      val (from, to) = (ring(i), ring((i + 1) % ring.size))
      val length = (to - from).length
      if (length > 0.01) {
        val within = (from + to) * 0.5 - (to - from).right * (0.05 / length)
        val house = index.last(within.x, within.z)
        val top = if (house < 0) unknownTop(from) else cell.heights.land(standing(house).foot.x, standing(house).foot.z) + standing(house).eaves
        val foot = Math.min(cell.heights.land(from.x, from.z), cell.heights.land(to.x, to.z)) - 1
        found += RegionWall(from.at(foot), to.at(foot), top - foot)
      }
    }

  private def unknownTop(at: GroundPoint): Double = cell.heights.land(at.x, at.z) + 3

  /** in pieces that follow the ground, as they are drawn: none in a house */
  private def addRow(standing: StandingRow): Unit = {
    val row = standing.row
    val points = row.line.points
    val height = 0.5 + heightOf(row)
    for (i <- FastRange(points.size - 1)) {
      val way = points(i + 1) - points(i)
      val pieces = Math.max(1, Math.ceil(way.length / 10).toInt)
      if (way.length > 0.01) for (k <- FastRange(pieces)) {
        val (from, to) = (points(i) + way * (k.toDouble / pieces), points(i) + way * ((k + 1.0) / pieces))
        val middle = (from + to) * 0.5
        if (!index.contains(middle.x, middle.z)) {
          val aside = way.right * (StandingRow.thickness(row.kind) / 2 / way.length)
          def foot(at: GroundPoint): Pga3dPoint = at.at(cell.heights.land(at.x, at.z) - 0.5)
          found += RegionWall(foot(from + aside), foot(to + aside), height) += RegionWall(foot(to - aside), foot(from - aside), height)
          if (standing.isOpenAtStart && i == 0 && k == 0) found += RegionWall(foot(from - aside), foot(from + aside), height)
          if (standing.isOpenAtEnd && i == points.size - 2 && k == pieces - 1) found += RegionWall(foot(to + aside), foot(to - aside), height)
        }
      }
    }
  }
}


private object WallFinder {
  /** metres: a house that begins higher is one to go under */
  private inline val headroom = 2.5

  /** as it is drawn */
  private def heightOf(row: RegionRow): Double = row.kind match {
    case RowKind.CityWall => Math.max(row.height, 2.5)
    case RowKind.RetainingWall => Math.min(row.height, 0.9)
    case RowKind.Fence => Math.min(row.height, 3)
    case _ => row.height
  }
}
