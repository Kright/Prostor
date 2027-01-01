package me.kright.prostor.region.surface

import me.kright.prostor.model.CellRange
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class KnownCellsSuite extends AnyFunSuite {
  private val nothing = new KnownCell(null.asInstanceOf[CellFloors], null.asInstanceOf[CellWalls], own = ArraySeq.empty, beside = ArraySeq.empty)
  private var now = 0.0
  private var made = 0
  private val cells = new KnownCells(CellRange(0, 0, 9, 9, 500), most = 3, executor = null, seconds = () => now)({ _ =>
    made += 1
    nothing
  })

  test("a cell is made once while somebody asks for it, those that nobody asks for go when others come") {
    for (step <- 0 until 10) {
      now += 6
      for (_ <- 0 until 5) cells.ask(0, 0)
      cells.ask(step, 5)
    }
    assert(made == 11 && cells.heldCells.length <= 4)
    assert(cells.get(0, 0) != null && cells.get(9, 5) != null && cells.get(1, 5) == null)
  }

  test("more than the most are held while all of them are asked for") {
    val before = made
    for (_ <- 0 until 20) {
      now += 6
      for (ix <- 0 until 8) cells.ask(ix, 8)
    }
    assert(made == before + 8)
  }

  test("beyond the region there is none") {
    assert(cells.ask(-1, 0) == null && cells.ask(0, 10) == null && cells.get(10, 0) == null)
  }
}
