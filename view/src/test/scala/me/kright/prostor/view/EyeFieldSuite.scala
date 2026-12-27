package me.kright.prostor.view

import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class EyeFieldSuite extends AnyFunSuite {
  private val cockpit = TestCameras.cockpit(Pga3dMotor.id, 640, 400)

  private def withCamera(viewpoint: Viewpoint, i: Int)(change: Camera => Camera): Viewpoint =
    viewpoint.copy(groups = viewpoint.groups.updated(i, viewpoint.groups(i).copy(cameras = viewpoint.groups(i).cameras.map(change))))

  test("a map holds for a viewer who has moved and turned with all displays, and is the same then") {
    val random = new Random(1)
    val field = new EyeField(cockpit)
    for (_ <- 0 until 100) {
      val moved = TestCameras.cockpit(TestCameras.pose(random, limit = 10_000), 640, 400)
      assert(field.holdsFor(moved))
      for ((screen, other) <- field.screens.zip(new EyeField(moved).screens); (x, y) <- Seq((0.0, 0.0), (1.0, 0.3), (0.5, 1.0)))
        assert((screen.rayAt(x, y) - other.rayAt(x, y)).norm < 1e-5)
    }
  }

  test("its axes turn with the viewer") {
    val random = new Random(2)
    val field = new EyeField(cockpit)
    for (_ <- 0 until 20) {
      val moved = TestCameras.cockpit(TestCameras.pose(random, limit = 100), 640, 400)
      val (right, up, ahead) = (field.rightOf(moved), field.upOf(moved), field.aheadOf(moved))
      for (((screen, group), x) <- field.screens.zip(moved.groups).zip(Seq(0.1, 0.5, 1.0))) {
        val seen = group.cameras(0).towards(x, 0.2)
        assert((screen.rayAt(x, 0.2) - Pga3dVector(seen antiDotI right, seen antiDotI up, seen antiDotI ahead)).norm < 1e-5)
      }
    }
  }

  test("it does not hold for a display turned by a hundredth of a degree, another window, other pixels, fewer displays, eyes instead of monitors") {
    val field = new EyeField(cockpit)
    val aside = Pga3dVector(0.0002, 0, 0)
    for (i <- 0 until 3) {
      assert(!field.holdsFor(withCamera(cockpit, i)(camera => camera.copy(forward = camera.forward + aside))), i)
      assert(!field.holdsFor(withCamera(cockpit, i)(camera => camera.copy(up = camera.up + Pga3dVector(0.001, 0, 0.001)))), i)
      assert(!field.holdsFor(withCamera(cockpit, i)(camera => camera.copy(window = camera.window.copy(top = camera.window.top + 1e-4)))), i)
    }
    assert(!field.holdsFor(TestCameras.cockpit(Pga3dMotor.id, 641, 400)))
    assert(!field.holdsFor(cockpit.copy(groups = cockpit.groups.take(2))))
    assert(!field.holdsFor(cockpit.copy(groups = ArraySeq(cockpit.groups(2), cockpit.groups(1), cockpit.groups(0)))))
    assert(!new EyeField(TestCameras.headset(640, 400)).holdsFor(cockpit))
  }

  test("the way ahead is the middle of the displays: x to the right, y up, neighbours share an edge") {
    val screens = new EyeField(cockpit).screens
    assert(screens(1).rayAt(1, 0.5).x > screens(1).rayAt(0, 0.5).x && screens(1).rayAt(0.5, 0).y > screens(1).rayAt(0.5, 1).y)
    for (i <- 0 until 2; y <- Seq(0.0, 0.5, 1.0))
      assert((screens(i).rayAt(1, y).normalizedByNorm - screens(i + 1).rayAt(0, y).normalizedByNorm).norm < 1e-6)
  }

  test("strips between displays, last in the row of groups, are on the map where they stand, and it holds while they are there") {
    val random = new Random(3)
    // two centimetres at the edge of each neighbour of the middle monitor, higher than it
    def withStrips(car: Pga3dMotor): Viewpoint = {
      val shown = TestCameras.cockpit(car, 640, 400)
      val strips = for ((x, i) <- ArraySeq(0.61, -0.61).zipWithIndex) yield {
        val strip = Pga3dRectangle(Pga3dPoint(x, 0, 0.8), halfRight = Pga3dVector(-0.01, 0, 0), halfUp = Pga3dVector(0, 0.4, 0))
        ViewGroup(Camera.through(car.sandwich(strip), shown.position), x = 1920 + 11 * i, y = 0, width = 11, height = 457)
      }
      shown.copy(groups = shown.groups ++ strips)
    }

    val field = new EyeField(withStrips(Pga3dMotor.id))
    assert(field.screens.size == 5 && !field.holdsFor(cockpit) && !new EyeField(cockpit).holdsFor(field.viewpoint))
    for (_ <- 0 until 20) {
      val moved = withStrips(TestCameras.pose(random, limit = 100))
      assert(field.holdsFor(moved))
      val (right, up, ahead) = (field.rightOf(moved), field.upOf(moved), field.aheadOf(moved))
      for ((group, screen) <- moved.groups.zip(field.screens); x <- Seq(0.0, 0.5, 1.0); y <- Seq(0.0, 0.5, 1.0)) {
        val seen = group.cameras(0).towards(x, y).normalizedByNorm
        val ray = Pga3dVector(seen antiDotI right, seen antiDotI up, seen antiDotI ahead)
        assert((screen.rayAt(x, y).normalizedByNorm - ray).norm < 1e-5)
        val mapY = Math.log(ray.y / Math.hypot(ray.x, ray.z) + Math.hypot(ray.y / Math.hypot(ray.x, ray.z), 1))
        assert(Math.abs(Math.atan2(ray.x, ray.z) - field.middleX) < field.width / 2 + 1e-5 && Math.abs(mapY - field.middleY) < field.height / 2 + 1e-5)
      }
    }
  }
}
