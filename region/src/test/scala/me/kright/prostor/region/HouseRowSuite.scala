package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class HouseRowSuite extends AnyFunSuite {
  private def ring(points: (Double, Double)*): FlatArray[GroundPoint] = FlatArray.from(points.map((x, z) => GroundPoint(x, z)))

  private val block = new GroundShape(GroundShape.rectangle(0, 0, 90, 70).outline, scala.collection.immutable.ArraySeq(ring((14, 14), (76, 14), (76, 56), (14, 56))))

  test("a block around a court becomes houses that together are the block, each with a front no wider than was asked but at a corner") {
    val houses = HouseRow.of(block, _ => 15)
    assert(houses.length == 10)
    assert(Math.abs(houses.map(_.area).sum - block.area) < 1)
    assert(houses.forall(_.holes.isEmpty))
    assert(houses.forall(house => house.area > 14 * 7 && house.area < 30 * 14 * 2), houses.map(_.area))
  }

  test("a bar is cut through once at each place, though both of its long sides look out") {
    val houses = HouseRow.of(GroundShape.rectangle(0, 0, 100, 12), _ => 20)
    assert(houses.length == 5, houses.map(_.area))
    assert(houses.forall(house => house.outline.size == 4 && Math.abs(house.area - 240) < 1))
  }

  test("each run cuts it into the same houses in the same order, with the same first corners") {
    def corners: Seq[Seq[Double]] = HouseRow.of(block, _ => 15).map(_.outline.array.toSeq)
    val first = corners
    for (_ <- 0 until 100) assert(corners == first)
  }

  test("a small house and one that is deeper than a house can be stay whole") {
    val small = GroundShape.rectangle(0, 0, 14, 10)
    val hall = GroundShape.rectangle(0, 0, 100, 60)
    assert(HouseRow.of(small, _ => 12).head eq small)
    assert(HouseRow.of(hall, _ => 15).head eq hall)
  }

  test("whatever the outline, nothing is lost and nothing overlaps") {
    val random = new Random(7)
    for (_ <- 0 until 2000) {
      val corners = 3 + random.nextInt(12)
      val points = Seq.tabulate(corners) { i =>
        val angle = 2 * Math.PI * (i + 0.7 * random.nextDouble()) / corners
        val radius = random.between(8.0, 60.0)
        (radius * Math.cos(angle), radius * Math.sin(angle))
      }
      val shape = GroundShape.of(Jts.factory.createPolygon(Jts.ring(ring(points*))).nn).head
      val houses = HouseRow.of(shape, _ => random.between(9.0, 22.0))
      assert(Math.abs(houses.map(_.area).sum - shape.area) <= 0.0101 * shape.area)
      assert(houses.forall(house => house.area > 0 && house.outline.size >= 3))
    }
  }
}
