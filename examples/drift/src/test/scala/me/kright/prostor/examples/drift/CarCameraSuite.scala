package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.engine.FrameInput
import me.kright.prostor.examples.sounds.Gamepad
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

class CarCameraSuite extends AnyFunSuite {
  private val dt = 1.0 / 60
  private val car = Placement.at(3, 0, -5, yaw = 0.7).pose

  private def turned(camera: CarCamera, seconds: Double, car: Pga3dMotor = car, pad: Gamepad = new Gamepad)(ask: FrameInput => Unit): Unit = {
    val input = new FrameInput
    for (_ <- 0 until (seconds / dt).round.toInt) {
      input.begin()
      ask(input)
      camera.turn(input, pad, car, dt)
    }
  }

  private def settled(): CarCamera = {
    val camera = new CarCamera
    turned(camera, 5)(_ => ())
    camera
  }

  private def poseOf(camera: CarCamera, car: Pga3dMotor): Pga3dMotor = camera.pose(car, Roadster.seat(car, new BodyLean))

  /** from the car to the camera, metres in its own axes */
  private def place(camera: CarCamera, car: Pga3dMotor = car): Pga3dVector = {
    val away = poseOf(camera, car).origin - car.origin
    Pga3dVector(away.antiDotI(car.axisX), away.antiDotI(car.axisY), away.antiDotI(car.axisZ))
  }

  private def isBehind(camera: CarCamera, car: Pga3dMotor = car): Boolean = {
    val away = place(camera, car)
    Math.abs(away.x) < 0.1 && away.z < -4 && away.y > 1 && poseOf(camera, car).axisZ.antiDotI(car.axisZ) > 0.98
  }

  test("it stands behind the car, and comes there again when the car has turned") {
    val camera = settled()
    assert(isBehind(camera), place(camera).toString)
    val aside = Placement.at(3, 0, -5, yaw = 2.5).pose
    turned(camera, 0.1, aside)(_ => ())
    assert(!isBehind(camera, aside))
    turned(camera, 5, aside)(_ => ())
    assert(isBehind(camera, aside))
  }

  test("the mouse turns it round the car, and it comes back some seconds after the mouse is still") {
    val camera = settled()
    turned(camera, 0.5)(_.dx = 10)
    assert(Math.abs(place(camera).x) > 3, "300 pixels are 86 degrees")
    val turnedTo = place(camera)
    turned(camera, CarCamera.patience - 0.2)(_ => ())
    assert((place(camera) - turnedTo).norm < 1e-3, "it waits")
    turned(camera, 3)(_ => ())
    assert(isBehind(camera), place(camera).toString)
  }

  test("the right stick turns it to where it is moved, and it comes back a second after the thumb lets go; Y is another view") {
    val pad = new Gamepad
    def hold(aside: Double, down: Double, buttons: Int = 0): Gamepad = {
      pad.hold(buttons, Map(GLFW_GAMEPAD_AXIS_RIGHT_X -> aside, GLFW_GAMEPAD_AXIS_RIGHT_Y -> down))
      pad
    }

    val camera = settled()
    turned(camera, 0.5, pad = hold(1, 0))(_ => ())
    val right = place(camera)
    assert(poseOf(camera, car).axisZ.antiDotI(car.axisX) < -0.5 && right.x > 3, "it looks to the right, so it stands on the left")
    turned(camera, CarCamera.patienceOfStick - 0.1, pad = hold(0, 0))(_ => ())
    assert((place(camera) - right).norm < 1e-3, "it waits")
    turned(camera, 3, pad = pad)(_ => ())
    assert(isBehind(camera), place(camera).toString)
    turned(camera, 0.2, pad = hold(0, 1))(_ => ())
    assert(place(camera).y > 2.5, "it looks down")
    turned(camera, dt, pad = hold(0, 0, 1 << GLFW_GAMEPAD_BUTTON_Y))(_ => ())
    assert(camera.view == DriftView.seat)
  }

  test("the wheel brings it nearer and farther, neither into the car nor out of sight") {
    val camera = settled()
    val usual = place(camera).norm
    turned(camera, 0.1)(_.wheel = 1)
    turned(camera, 1)(_ => ())
    assert(place(camera).norm < usual * 0.8)
    turned(camera, 1)(_.wheel = 1)
    assert(place(camera).z < Roadster.box.min.z - 0.5)
    turned(camera, 2)(_.wheel = -1)
    assert(place(camera).norm > usual * 3 && place(camera).norm < 60)
  }

  test("in the seat the mouse turns the head, which stays where it is") {
    val camera = new CarCamera(DriftView.seat)
    turned(camera, 1)(_ => ())
    val ahead = poseOf(camera, car)
    assert(ahead.axisZ.antiDotI(car.axisZ) > 0.98 && (ahead.origin - Roadster.seat(car, new BodyLean).origin).norm < 1e-9)
    turned(camera, 0.5)(_.dx = 5)
    val aside = poseOf(camera, car)
    assert(aside.axisZ.antiDotI(car.axisX) < -0.5, "to the right")
    assert((aside.origin - ahead.origin).norm < 1e-9)
  }

  test("C goes to the seat, aside and behind again, each looks at the car or out of it") {
    val camera = settled()
    val seen = for (_ <- 0 until 3) yield {
      turned(camera, dt)(_.keys.set(GLFW_KEY_C, isDown = true))
      turned(camera, 3)(_ => ())
      val pose = poseOf(camera, car)
      if (camera.view == DriftView.aside) assert((car.origin - pose.origin).normalizedByNorm.antiDotI(pose.axisZ) > 0.98)
      camera.view
    }
    assert(seen == Seq(DriftView.seat, DriftView.aside, DriftView.behind) && isBehind(camera))
  }
}
