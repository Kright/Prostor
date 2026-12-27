package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.Placement
import me.kright.prostor.view.{Camera, DisplayArea, Displays}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class EdgeMarkSuite extends AnyFunSuite {
  /** looks along +z, so its right is −x */
  private val camera: Camera =
    Displays.single(fovY = 0.95, aspect = 16 / 9.0).viewpoint(Placement.at(10, 100, 20).pose, ArraySeq(DisplayArea(0, 0, 1600, 900))).groups(0).cameras(0)

  private def mark(right: Double, up: Double, ahead: Double): EdgeMark = EdgeMark.towards(Pga3dPoint(10 - right, 100 + up, 20 + ahead), camera)

  test("what is ahead but above or below the picture has its mark there, over its own place") {
    val (above, below) = (mark(right = 20, up = 300, ahead = 100), mark(right = -20, up = -300, ahead = 100))
    assert(above.arrow == "↑" && above.y < 0.2 && above.x > 0.55 && above.x < 0.7)
    assert(below.arrow == "↓" && below.y > 0.8 && below.x < 0.45 && below.x > 0.3)
  }

  test("beside, ahead or behind it is at the edge to which the turn is shorter, at the height where the thing will be seen") {
    for (ahead <- ArraySeq(100, 0, -100, -900); (right, arrow, x) <- ArraySeq((300, "→", 0.98), (-300, "←", 0.02))) {
      val level = mark(right, up = 0, ahead)
      assert(level.arrow == arrow && level.x == x && Math.abs(level.y - 0.5) < 1e-9, s"$right, $ahead")
      assert(mark(right, up = 60, ahead).y < 0.5 && mark(right, up = -60, ahead).y > 0.5)
    }
  }

  test("straight behind it is on the right, a little aside of that on its side") {
    assert(mark(right = 0, up = 0, ahead = -500) == EdgeMark("→", 0.98, mark(right = 300, up = 0, ahead = 0).y))
    assert(mark(right = 1, up = 0, ahead = -500).arrow == "→" && mark(right = -1, up = 0, ahead = -500).arrow == "←")
  }

  test("right over the eye, under it and at it the mark is still in the picture") {
    for (up <- ArraySeq(500, -500, 0); mark <- ArraySeq(mark(right = 0, up, ahead = 0))) assert(mark.x == 0.98 && mark.y >= 0.1 && mark.y <= 0.9)
  }
}
