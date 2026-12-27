package me.kright.prostor.loading

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class WayAheadSuite extends AnyFunSuite {
  private val box = Pga3dAABB(Pga3dPoint(-1, -2, -3), Pga3dPoint(1, 2, 3))

  test("the distance is that of the nearest of many points of the way") {
    val random = new Random(1)

    def point(): Pga3dPoint = Pga3dPoint(random.between(-20.0, 20.0), random.between(-20.0, 20.0), random.between(-20.0, 20.0))

    for (_ <- 0 until 500) {
      val (from, to) = (point(), point())
      val nearest = (0 to 2000).map { i =>
        val at = from + (to - from) * (i / 2000.0)
        new WayAhead(at, at).distanceTo(box)
      }.min
      val distance = new WayAhead(from, to).distanceTo(box)
      assert(distance <= nearest + 1e-4 && distance > nearest - 0.03, s"$from $to")
    }
  }

  test("who stands is as far as they are, who is inside or passes through is at nothing") {
    val (far, inside) = (Pga3dPoint(5, 0, 0), Pga3dPoint(0.5, 1, 1))
    assert(new WayAhead(far, far).distanceTo(box) == 4 && new WayAhead(inside, inside).distanceTo(box) == 0)
    assert(new WayAhead(far, inside).distanceTo(box) == 0 && new WayAhead(inside, far).distanceTo(box) == 0)
    assert(new WayAhead(far, Pga3dPoint(-5, 0, 0)).distanceTo(box) < 0.01)
  }
}
