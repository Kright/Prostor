package me.kright.prostor.view

import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class DisplayPlaceSuite extends AnyFunSuite {
  private val camera = Camera(Pga3dMotor.addVector(Pga3dVector(3, 2, 1)), fovY = 1.0, aspect = 1.6)
  private val single = Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, x = 0, y = 0, width = 1280, height = 800)))

  /** the left one looks to the left by a right angle, +x of the pose, the right one to the right */
  private val three = {
    val eye = Pga3dPoint(0, 0, 0)
    val screens = ArraySeq(Pga3dVector(1, 0, 0), Pga3dVector(0, 0, 1), Pga3dVector(-1, 0, 0)).map { ahead =>
      Pga3dRectangle(eye + ahead, halfRight = Pga3dVector.crossRightHanded(ahead, Pga3dVector(0, 1, 0)), halfUp = Pga3dVector(0, 0.6, 0))
    }
    Viewpoint(eye, screens.zipWithIndex.map((screen, i) => ViewGroup(Camera.through(screen, eye), x = 1280 * i, y = 0, width = 1280, height = 768)))
  }

  test("a point is where the ray through that place goes, near and far") {
    val random = new Random(8)
    for (_ <- 0 until 100) {
      val (x, y) = (random.between(-0.5, 1.5), random.between(-0.5, 1.5))
      val place = single.onDisplay(camera.eye + camera.towards(x, y) * random.between(0.01, 1e5)).nn
      assert(place.display == 0 && Math.abs(place.x - x) < 1e-9 && Math.abs(place.y - y) < 1e-9)
      assert(place.isShown == (x >= 0 && x <= 1 && y >= 0 && y <= 1))
    }
  }

  test("what is behind the eye is nowhere, and so is the eye") {
    assert(single.onDisplay(camera.eye - camera.axisForward + camera.axisRight * 5) == null)
    assert(single.onDisplay(camera.eye) == null)
  }

  test("of three displays it is the one that shows the point, or the one it is the least beside") {
    def displayOf(x: Double, y: Double, z: Double): (Int, Boolean) = {
      val place = three.onDisplay(Pga3dPoint(x, y, z)).nn
      (place.display, place.isShown)
    }

    assert(displayOf(9, 0, 1) == (0, true) && displayOf(1, 0, 9) == (1, true) && displayOf(-9, 0, 1) == (2, true))
    assert(displayOf(9, 90, 1) == (0, false) && displayOf(-9, 0, -20) == (2, false))
    assert(three.onDisplay(Pga3dPoint(0, 0, -9)) == null)
  }
}
