package me.kright.prostor.osm.source

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.{CellRange, WorldCell}
import me.kright.prostor.osm.*
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

/** Deals the features of a map out to cells, by [[RegionCuts]]: houses whole, all other areas cut. */
private[osm] final class CellCutter(range: CellRange) {
  private val cells = Array.fill(range.columns * range.rows)(new CellContent)
  private val cuts = new RegionCuts(range)

  def add(features: MapFeatures): Unit = {
    for (spot <- features.spots) cuts.near(spot.place, spot.place, RegionCell.margin)(at(_).spots += spot)
    for (line <- features.lines; points = line.line.points) cuts.line(points) { (cell, first, last) =>
      at(cell).lines += (if (first == 0 && last == points.size - 1) line else line.copy(
        line = new GroundLine(new FlatArray[GroundPoint](points.array.slice(first * 2, (last + 1) * 2), last + 1 - first)), nodes = line.nodes.slice(first, last + 1)))
    }
    for (area <- features.areas) {
      if (area.isBuilding || area.isPart) cuts.near(area.shape, if (area.isPart) CellCutter.marginOfParts else RegionCell.margin)(at(_).areas += area)
      else cuts.shape(area.shape)((cell, piece) => at(cell).areas += area.copy(shape = piece))
    }
  }

  def result: Iterator[(WorldCell, MapFeatures)] =
    for ((content, number) <- cells.iterator.zipWithIndex)
      yield WorldCell(range.firstX + number % range.columns, range.firstZ + number / range.columns, RegionCell.side) -> new MapFeatures(content.spots.result(), content.lines.result(), content.areas.result())

  private def at(cell: WorldCell): CellContent = cells((cell.iz - range.firstZ) * range.columns + cell.ix - range.firstX)
}


private[osm] object CellCutter {
  /** a part of a house of 500 m is still told to the cell where the middle of the house lies */
  val marginOfParts: Double = 250
}


private final class CellContent {
  val spots = ArraySeq.newBuilder[MapSpot]
  val lines = ArraySeq.newBuilder[MapLine]
  val areas = ArraySeq.newBuilder[MapArea]
}
