package me.kright.prostor.region.surface

import me.kright.prostor.region.{RegionCell, RegionRow, RowKind}

import scala.collection.immutable.ArraySeq

/** A wall, a fence or a rail along a line as it stands, or a piece of one between two openings: what is drawn and what physics are told come from here.
 *
 * @param row           its line is that of the piece
 * @param isOpenAtStart and `isOpenAtEnd`: a street or a path goes through there; at its other ends it is as the map has it */
final case class StandingRow(row: RegionRow, isOpenAtStart: Boolean = false, isOpenAtEnd: Boolean = false)


object StandingRow {
  /** Those of a cell. A carriageway or a path that crosses one opens it, if it goes on behind it and is no bridge above; one that lies along in a carriageway stands at its edge. */
  def of(cell: RegionCell): ArraySeq[StandingRow] = {
    val finder = new OpeningFinder(cell)
    cell.rows.filter(row => !row.isOnBridge && thickness(row.kind) > 0).flatMap(finder.standing)
  }

  /** metres; 0 for what is no wall */
  def thickness(kind: RowKind): Double = kind match {
    case RowKind.CityWall => 1.4
    case RowKind.Wall => 0.35
    case RowKind.RetainingWall => 0.45
    case RowKind.Fence | RowKind.GuardRail => 0.05
    case RowKind.Trees | RowKind.Hedge | RowKind.Cliff => 0
  }
}
