package me.kright.prostor.region

import me.kright.prostor.model.CellRange
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class HeightsMakerSuite extends AnyFunSuite {
  /** hills, roofs, a coast in the south, a river that falls through all of it, a lake, canals with a pond between them */
  private val cells = CellRange(-10, -9, 11, 10, RegionCell.side)

  private def terrain(at: GroundPoint): Double =
    if (at.x > 3400 && at.z > -3900 && at.z < -1400) 70 else (if (at.z > 4000) -30 else (4000 - at.z) * 0.012) + 15 * Math.sin(at.x / 900) * Math.cos(at.z / 700) + (if (Math.floorMod(Math.round(at.x / 40), 3L) == 0 && Math.floorMod(Math.round(at.z / 40), 2L) == 0) 12 else 0)

  private val waters: ArraySeq[RegionWater] = {
    def box(id: Long, kind: WaterKind, west: Double, north: Double, east: Double, south: Double): RegionWater = RegionWater(id, GroundShape.rectangle(west, north, east, south), kind)

    val bends = ArraySeq.from(-9 to 7).map(i => box(1, WaterKind.River, 300 * (i % 3) + 100 * i, i * 500, 300 * (i % 3) + 100 * i + 900, i * 500 + 130)) ++
      ArraySeq.from(-9 to 7).map(i => box(1, WaterKind.River, 300 * (i % 3) + 100 * i + 400, i * 500, 300 * (i % 3) + 100 * i + 500, i * 500 + 560))
    val canals = ArraySeq.from(0 until 12).map(i => box(2, WaterKind.Canal, -4500 + i * 200, -3000, -4470 + i * 200, -900)) :+ box(2, WaterKind.Canal, -4500, -2000, -2200, -1970)
    val ponds = ArraySeq(box(3, WaterKind.Lake, -4440, -1800, -4350, -1700), box(4, WaterKind.Lake, 3500, -3800, 5400, -1500), box(5, WaterKind.Lake, 4000, 200, 4090, 300))
    bends ++ canals ++ ponds :+ box(6, WaterKind.Sea, -5000, 4000, 6000, 5500)
  }

  private def maker(step: Double): HeightsMaker = new HeightsMaker(cells, terrain, _ => waters, step)

  test("any part of a region is to the bit what it is in the whole of it") {
    val random = new Random(1)
    for (step <- ArraySeq(10.0, 20.0, 60.0)) {
      val made = maker(step)
      val all = made.all
      assert(all.waterLevel == 0 && all.beds.rows == made.whole.rows)
      for (_ <- 0 until 12) {
        val (row, column) = (random.nextInt(made.whole.rows - 60), random.nextInt(made.whole.columns - 60))
        val part = GridPart(row, column, 60, 60)
        val own = made.part(part)
        part.foreach((r, c) => assert(own.beds.heights(r - row, c - column) == all.beds.heights(r, c) && own.waters.heights(r - row, c - column) == all.waters.heights(r, c), s"$r, $c by $step m"))
        assert(own.beds.x == all.beds.x + column * step && own.beds.z == all.beds.z + row * step)
        if (made.isOpenSea(part)) assert(own.bed(own.beds.x + 5, own.beds.z + 5) == HeightsMaker.bedOfSea && own.water(own.beds.x + 5, own.beds.z + 5) == 0)
      }
    }
  }

  test("water that goes through many squares has no step in it: a river falls evenly, a lake is level") {
    val all = maker(step = 20).all
    val (beds, levels) = (all.beds.heights, all.waters.heights)
    def isWet(row: Int, column: Int): Boolean = beds(row, column) < levels(row, column)
    // between the canals and the lake, down to 1 km from the sea
    val river = GridPart(firstRow = 1000 / 20, firstColumn = 3500 / 20, rows = 7500 / 20, columns = 5300 / 20)
    var (points, most) = (0, 0.0)
    river.foreach((row, column) => if (isWet(row, column) && isWet(row + 1, column)) {
      points += 1
      most = Math.max(most, Math.abs(levels(row + 1, column) - levels(row, column)))
    })
    assert(points > 1000 && most < 1.2, s"$points, $most")
    for (x <- 3600 to 5300 by 100; z <- -3700 to -1600 by 100) assert(all.water(x, z) == all.water(4000, -3000))
  }
}
