package me.kright.prostor.model

import org.scalatest.funsuite.AnyFunSuite

class CellRangeSuite extends AnyFunSuite {
  test("each place is in one cell, that on a line in the one to the south or the east of it") {
    assert(WorldCell.at(0, 0, 500) == WorldCell(0, 0, 500) && WorldCell.at(-1e-9, 499, 500) == WorldCell(-1, 0, 500))
    assert(WorldCell(2, -1, 40).contains(80, -40) && !WorldCell(2, -1, 40).contains(120, -40) && !WorldCell(2, -1, 40).contains(80, 0))
  }

  test("a range has the cells that a rectangle touches, the nearest to the middle first") {
    val range = CellRange.around(-10, -10, 1200, 499, side = 500)
    assert(range == CellRange(-1, -1, 2, 0, 500) && range.columns == 4 && range.rows == 2)
    assert(range.cells.length == 8 && range.cells.take(4).toSet == CellRange(-1, -1, 0, 0, 500).cells.toSet && range.cells.last.ix == 2)
    assert(range.cells.forall(range.contains) && !range.contains(WorldCell(3, 0, 500)) && !range.contains(WorldCell(0, 0, 250)))
    assert(range.west == -500 && range.south == 500)
  }

  test("a range tells of places and of squares of other grids") {
    val range = CellRange(-1, 0, 2, 1, 500)
    assert(range.contains(-500, 0) && range.contains(1500, 1000) && !range.contains(1500.1, 0) && !range.contains(0, -0.1))
    assert(range.covers(WorldCell(0, 0, 1000)) && !range.covers(WorldCell(1, 0, 1000)) && range.overlaps(WorldCell(1, 0, 1000)))
    assert(!range.overlaps(WorldCell(3, 0, 500)) && !range.overlaps(WorldCell(0, -1, 1000)))
  }

  test("cells near a place are those within reach, or the nearest ones") {
    val range = CellRange(-10, -10, 9, 9, 500)
    assert(range.near(100, 700, 250) == CellRange(-1, 0, 0, 1, 500) && range.near(0, 0, Double.PositiveInfinity) == range)
    assert(range.near(90_000, 0, 100) == CellRange(9, -1, 9, 0, 500))
  }

  test("a cell is made up of the cells of a finer grid, row by row") {
    assert(WorldCell(-1, 1, 1000).cells(500).toSeq == Seq(WorldCell(-2, 2, 500), WorldCell(-1, 2, 500), WorldCell(-2, 3, 500), WorldCell(-1, 3, 500)))
    assert(WorldCell(-1, 1, 1000).cells(1000).toSeq == Seq(WorldCell(-1, 1, 1000)))
  }

  test("two ranges of one grid have cells in common or none") {
    val range = CellRange(0, 0, 3, 3, 500)
    assert(range.common(CellRange(2, -4, 9, 1, 500)) == CellRange(2, 0, 3, 1, 500))
    assert(range.common(CellRange(4, 0, 5, 5, 500)) == null && range.wider(1) == CellRange(-1, -1, 4, 4, 500))
    intercept[IllegalArgumentException](range.common(CellRange(0, 0, 3, 3, 250)))
  }
}
