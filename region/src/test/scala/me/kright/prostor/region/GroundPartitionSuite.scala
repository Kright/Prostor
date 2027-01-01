package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.WorldCell
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class GroundPartitionSuite extends AnyFunSuite {
  private val cell = WorldCell(0, 0, RegionCell.side)
  private val whole = RegionCell.side * RegionCell.side

  private def line(points: (Double, Double)*): FlatArray[GroundPoint] = {
    val line = FlatArray[GroundPoint](points.length)
    for (((x, z), i) <- points.zipWithIndex) line(i) = GroundPoint(x, z)
    line
  }

  private def ring(west: Double, north: Double, east: Double, south: Double): FlatArray[GroundPoint] =
    line((west, north), (west, south), (east, south), (east, north), (west, north))

  /** once and without a gap, and each triangle knows its neighbours */
  private def assertCovers(pieces: GroundPartition, clue: String): Unit = {
    val areas = new GroundProbe(pieces).areas
    assert(areas.forall(_ > 0) || areas.forall(_ < 0), clue)
    assert(Math.abs(areas.sum.abs - whole) < 1e-3 && Math.abs(pieces.sizes.map(_.abs).sum - whole) < 1e-3, clue)
    for (corner <- pieces.across.indices; other = pieces.across(corner) if other >= 0) {
      assert(pieces.across(other) == corner, clue)
      assert(pieces.corners(corner) == pieces.corners(pieces.next(other)) && pieces.corners(other) == pieces.corners(pieces.next(corner)), clue)
    }
    for (corner <- pieces.across.indices if pieces.across(corner) < 0) {
      val (a, b) = (pieces.points(pieces.corners(corner)), pieces.points(pieces.corners(pieces.next(corner))))
      assert(ArraySeq(0.0, RegionCell.side).exists(side => a.x == side && b.x == side || a.z == side && b.z == side), clue)
    }
  }

  test("without borders a cell is one piece") {
    val pieces = GroundPartition.of(cell, Nil)
    assertCovers(pieces, "empty")
    assert(pieces.samples.size == 1 && pieces.broken == 0)
  }

  test("squares over each other part the ground into what is in one, in both and in none") {
    val pieces = GroundPartition.of(cell, ArraySeq(ring(100, 100, 200, 200), ring(150, 150, 250, 250)))
    val probe = new GroundProbe(pieces)
    assertCovers(pieces, "squares")
    assert(ArraySeq((110.0, 110.0), (175.0, 175.0), (240.0, 240.0), (20.0, 20.0)).map(probe.regionAt(_, _)).distinct.length == 4)
    assert(pieces.samples.size == 4 && Math.abs(pieces.sizes(probe.regionAt(175, 175)).abs - 2500) < 1e-6)
  }

  test("lines that lie on each other, touch, cross themselves or are a point break nothing") {
    val pieces = GroundPartition.of(cell, ArraySeq(ring(100, 100, 200, 200), ring(100, 100, 200, 200), ring(200, 100, 300, 200), ring(0, 0, 500, 500), line((50, 50), (50, 50)),
      line((300, 300), (400, 400), (300, 400), (400, 300), (300, 300)), line((100, 100), (200.001, 200.004))))
    assertCovers(pieces, "broken lines")
    assert(pieces.broken == 0)
  }

  test("two hundred lines anywhere cover the cell once") {
    for (seed <- 0 until 5) {
      val random = new Random(seed)
      def at: (Double, Double) = (random.nextDouble() * 700 - 100, random.nextDouble() * 700 - 100)
      val pieces = GroundPartition.of(cell, Seq.fill(200)(line(at, at)))
      assertCovers(pieces, s"seed $seed")
      assert(pieces.broken == 0, s"seed $seed")
    }
  }

  test("cells side by side have the same vertices on their border") {
    val random = new Random(7)
    def at: (Double, Double) = (random.nextDouble() * 900 + 50, random.nextDouble() * 500)
    val lines = Seq.fill(100)(line(at, at, at))
    val isBent = (a: GroundPoint, b: GroundPoint) => (a - b).length > 30
    val (west, east) = (GroundPartition.of(cell, lines, isBent = isBent), GroundPartition.of(WorldCell(1, 0, RegionCell.side), lines, isBent = isBent))
    val (ofWest, ofEast) = (new GroundProbe(west).borderPoints(_.x == 500), new GroundProbe(east).borderPoints(_.x == 500))
    assert(ofWest.size > 30 && ofWest == ofEast)
  }
}
