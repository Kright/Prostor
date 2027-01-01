package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.{CellRange, WorldCell}
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.operation.overlayng.OverlayNG

import scala.collection.mutable

/** Deals what is wider than a cell out to cells, as a [[RegionCell]] has it. A house goes whole to each cell that it touches or comes near to; a line by whole pieces between its points,
 * so what two cells have of it is the same to the bit; an area is cut along the border. */
final class RegionCuts(cells: CellRange) {
  /** @param first  the least x and z of a thing, `last` the greatest
   *  @param margin metres from the border of a cell that are near it */
  def near(first: GroundPoint, last: GroundPoint, margin: Double)(take: WorldCell => Unit): Unit = {
    val touched = CellRange.around(first.x - margin, first.z - margin, last.x + margin, last.z + margin, RegionCell.side).common(cells)
    if (touched != null) for (iz <- touched.firstZ to touched.lastZ; ix <- touched.firstX to touched.lastX) take(WorldCell(ix, iz, RegionCell.side))
  }

  def near(shape: GroundShape, margin: Double)(take: WorldCell => Unit): Unit = {
    val box = Jts.box(shape.outline)
    near(GroundPoint(box.getMinX, box.getMinY), GroundPoint(box.getMaxX, box.getMaxY), margin)(take)
  }

  /** With [[RegionCell.margin]]; `first` and `last` are numbers of points. A line that leaves a cell and comes back is told to it once more. */
  def line(points: FlatArray[GroundPoint])(take: (cell: WorldCell, first: Int, last: Int) => Unit): Unit = {
    // first piece of the run that goes on in a cell, and its last one
    val runs = mutable.LinkedHashMap.empty[WorldCell, (from: Int, to: Int)]
    for (i <- 0 until points.size - 1) {
      val (a, b) = (points(i), points(i + 1))
      near(GroundPoint(Math.min(a.x, b.x), Math.min(a.z, b.z)), GroundPoint(Math.max(a.x, b.x), Math.max(a.z, b.z)), RegionCell.margin) { cell =>
        val run = runs.getOrElse(cell, null)
        if (run == null) runs(cell) = (i, i)
        else if (run.to == i - 1) runs(cell) = (run.from, i)
        else {
          take(cell, run.from, run.to + 1)
          runs(cell) = (i, i)
        }
      }
    }
    for ((cell, run) <- runs) take(cell, run.from, run.to + 1)
  }

  def shape(shape: GroundShape)(take: (WorldCell, GroundShape) => Unit): Unit = {
    val whole = shape.toJts
    val box = whole.getEnvelopeInternal.nn
    val touched = CellRange.around(box.getMinX, box.getMinY, box.getMaxX, box.getMaxY, RegionCell.side).common(cells)
    if (touched != null) cut(whole, touched, isInside = cells.west <= box.getMinX && cells.north <= box.getMinY && cells.east >= box.getMaxX && cells.south >= box.getMaxY, take)
  }

  /** by halves, so that a long river is not gone through as a whole for each cell */
  private def cut(geometry: Geometry, among: CellRange, isInside: Boolean, take: (WorldCell, GroundShape) => Unit): Unit = {
    val piece = if (isInside) geometry else Jts.overlay(geometry, GroundShape.rectangle(among.west, among.north, among.east, among.south).toJts, OverlayNG.INTERSECTION)
    if (!piece.isEmpty) {
      if (among.columns == 1 && among.rows == 1) GroundShape.of(piece).foreach(take(WorldCell(among.firstX, among.firstZ, RegionCell.side), _))
      else if (among.columns >= among.rows) {
        val half = among.firstX + among.columns / 2
        cut(piece, among.copy(lastX = half - 1), isInside = false, take)
        cut(piece, among.copy(firstX = half), isInside = false, take)
      } else {
        val half = among.firstZ + among.rows / 2
        cut(piece, among.copy(lastZ = half - 1), isInside = false, take)
        cut(piece, among.copy(firstZ = half), isInside = false, take)
      }
    }
  }
}
