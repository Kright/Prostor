package me.kright.prostor.view

import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.TestCameras.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** The displays of the README, set up as it says. */
class CameraThroughSuite extends AnyFunSuite {
  private val glass = Pga3dRectangle(Pga3dPoint(-0.1, 0.3, 0.6), halfRight = Pga3dVector(-0.12, 0, 0.03), halfUp = Pga3dVector(0, 0.04, 0))

  test("a cockpit of three monitors in one picture: a pixel at a seam looks the same way from both sides, straight ahead is in the middle one") {
    val random = new Random(12)
    val car = pose(random, 1e5)
    val viewpoint = cockpit(car, width = 2560, height = 1440)
    val head = viewpoint.position

    val views = viewpoint.groups.map(group => GpuView(group, layer = 0, viewpoint.origin, scale = 1))
    for ((left, right, x) <- ArraySeq((views(0), views(1), 2560), (views(1), views(2), 5120)); y <- ArraySeq(0, 700, 1440)) {
      assert((lookingThrough(left, x, y).normalizedByNorm - lookingThrough(right, x, y).normalizedByNorm).norm < 1e-9, s"$x, $y")
    }
    val ahead = pictured(viewpoint.groups(1).cameras(0), head + car.axisZ * 100, viewpoint.origin)
    assert(ahead.x > 0 && ahead.x < 1 && ahead.y > 0 && ahead.y < 1)
    val leftDoor = pictured(viewpoint.groups(0).cameras(0), head + (car.axisX + car.axisZ) * 1.5, viewpoint.origin)
    assert(leftDoor.x > 0 && leftDoor.x < 1)
  }

  test("two eyes of OpenXR, whose poses look along -z: what is near stands further to the right for the left eye") {
    val viewpoint = headset(width = 2000, height = 2200)
    val eyes = viewpoint.groups(0).cameras
    val views = eyes.indices.map(eye => GpuView(viewpoint.groups(0), layer = eye, viewpoint.origin, scale = 1))
    assert(views(0).eye == Pga3dVector(-0.032, 1.7 - 1, 0) && views(1).eye == Pga3dVector(0.032, 1.7 - 1, 0))

    def tangentToTheRight(camera: Camera, place: Pga3dPoint): Double = {
      camera.window.left + camera.window.width * pictured(camera, place).x
    }

    val near = Pga3dPoint(0, 1.7, -1)
    val far = Pga3dPoint(0.5, 1.7, -1e6)
    assert(tangentToTheRight(eyes(0), near) > 0.03 && tangentToTheRight(eyes(1), near) < -0.03)
    assert(Math.abs(tangentToTheRight(eyes(0), far) - tangentToTheRight(eyes(1), far)) < 1e-6)
  }

  test("a mirror shows at 1 - x what the eye sees in the glass there, and nothing that is behind the glass") {
    val eye = Pga3dPoint(0.05, 0.2, 0)
    val seen = Camera.through(glass.copy(halfRight = -glass.halfRight), eye = glass.normalizedPlane.sandwich(eye).toPoint)
      .copy(near = eye v glass.normalizedPlane)
    val random = new Random(13)
    for (_ <- 0 until 1000) {
      val u = random.nextDouble()
      val v = random.nextDouble()
      val onGlass = glass.pointAt(2 * u - 1, 1 - 2 * v)
      val falling = (onGlass - eye).normalizedByNorm
      val normal = glass.normalizedNormal
      val reflected = falling - normal * (2 * falling.antiDotI(normal))
      val place = onGlass + reflected * random.between(0.01, 500.0)
      val found = pictured(seen, place)
      assert(Math.abs(found.x - (1 - u)) < 1e-9 && Math.abs(found.y - v) < 1e-9)
      assert(found.z > 0 && found.z < 1)
      assert(pictured(seen, onGlass - normal * 0.01).z > 1)
    }
  }

  test("an eye behind the screen, on it or nowhere is refused, for the picture would be of what is behind the eye") {
    val behind = glass.normalizedPlane.sandwich(Pga3dPoint(0, 0.2, 0)).toPoint
    for (eye <- ArraySeq(behind, glass.center, Pga3dPoint(Double.NaN, 0, 0))) {
      val message = intercept[IllegalArgumentException](Camera.through(glass, eye)).getMessage.nn
      assert(message.contains("the eye is not in front of the screen"), message)
    }
  }

  private def lookingThrough(view: GpuView, x: Double, y: Double): Pga3dVector = view.ray + view.rayX * x + view.rayY * y
}
