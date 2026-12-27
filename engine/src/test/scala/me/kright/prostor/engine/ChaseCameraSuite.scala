package me.kright.prostor.engine

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.ChaseCamera
import org.scalatest.funsuite.AnyFunSuite

class ChaseCameraSuite extends AnyFunSuite {
  private val car = Pga3dPoint(100, 1, -20)

  private def camera: ChaseCamera = new ChaseCamera(nearest = 3, usual = 5, farthest = 40)

  private def distance(camera: ChaseCamera): Double = (camera.behind(car, lift = 0) - car).norm

  private def wheel(camera: ChaseCamera, steps: Double, seconds: Double): Unit = {
    val input = new FrameInput
    input.wheel = steps
    camera.turn(input, dt = 0)
    camera.turn(new FrameInput, seconds)
  }

  test("the car is straight ahead, whichever way it is looked from, and under the middle by the lift") {
    val chase = camera
    for ((yaw, pitch) <- Seq((0.0, 0.0), (2.0, -0.3), (-1.0, 0.7))) {
      chase.flying.yaw = yaw
      chase.flying.pitch = pitch
      chase.flying.position = chase.behind(car, lift = 0)
      assert((chase.flying.position + chase.flying.forward * 5 - car).norm < 1e-9)

      chase.flying.position = chase.behind(car, lift = 0.2, times = 2)
      val seen = chase.flying.pose.reverse.sandwich(car)
      assert(Math.abs(seen.x) < 1e-9 && Math.abs(seen.y + 1) < 1e-9 && Math.abs(seen.z - 10) < 1e-9)
    }
  }

  test("the wheel brings it nearer and farther, not at once, and no nearer or farther than it is let") {
    val chase = camera
    assert(distance(chase) == 5)
    wheel(chase, steps = 1, seconds = 0.05)
    assert(distance(chase) < 5 && distance(chase) > 4.25)
    wheel(chase, steps = 0, seconds = 10)
    assert(Math.abs(distance(chase) - 4.25) < 1e-9)
    wheel(chase, steps = 100, seconds = 10)
    assert(Math.abs(distance(chase) - 3) < 1e-9)
    wheel(chase, steps = -100, seconds = 10)
    assert(Math.abs(distance(chase) - 40) < 1e-9)
    chase.standAt(7)
    wheel(chase, steps = 0, seconds = 1)
    assert(Math.abs(distance(chase) - 7) < 1e-9)
  }

  test("the mouse turns it while the pointer is held") {
    val chase = camera
    val input = new FrameInput
    input.capturesMouse = true
    input.dx = 100
    input.dy = -20
    chase.turn(input, dt = 0.01)
    chase.turn(input, dt = 0.01)
    assert(chase.flying.hasMouse && chase.flying.yaw != 0 && chase.flying.pitch > 0)
  }
}
