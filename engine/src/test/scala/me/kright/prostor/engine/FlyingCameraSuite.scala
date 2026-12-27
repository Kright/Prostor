package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class FlyingCameraSuite extends AnyFunSuite {
  private def held(buttons: Int*): FrameInput = {
    val input = new FrameInput
    buttons.foreach(input.keys.set(_, isDown = true))
    input
  }

  private def isNear(a: Pga3dVector, b: Pga3dVector): Boolean = (a - b).norm < 1e-9

  test("the pose looks where the camera does, level, for any yaw and pitch") {
    val random = new Random(10)
    for (_ <- 0 until 200) {
      val camera = new FlyingCamera(Pga3dPoint(1e5, 3, -7), yaw = random.between(-4.0, 4.0), pitch = random.between(-1.5, 1.5))
      val pose = camera.pose
      assert(isNear(pose.axisZ, camera.forward) && isNear(-pose.axisX, camera.right) && pose.axisY.y > 0)
      assert((pose.origin - camera.position).norm < 1e-9)
      assert(camera.right.y == 0 && Math.abs(camera.forward.antiDotI(camera.right)) < 1e-12)
    }
  }

  test("each key flies its way at the speed, two of them no faster, Shift ten times faster") {
    val ways = Seq(
      Seq(GLFW_KEY_W) -> Pga3dVector(0, 0, 10), Seq(GLFW_KEY_S) -> Pga3dVector(0, 0, -10), Seq(GLFW_KEY_D) -> Pga3dVector(-10, 0, 0),
      Seq(GLFW_KEY_A) -> Pga3dVector(10, 0, 0), Seq(GLFW_KEY_E) -> Pga3dVector(0, 10, 0), Seq(GLFW_KEY_Q) -> Pga3dVector(0, -10, 0),
      Seq(GLFW_KEY_W, GLFW_KEY_S) -> Pga3dVector(0, 0, 0), Seq(GLFW_KEY_W, GLFW_KEY_LEFT_SHIFT) -> Pga3dVector(0, 0, 100),
      Seq(GLFW_KEY_W, GLFW_KEY_E) -> Pga3dVector(0, 1, 1) * (10 / Math.sqrt(2)))
    for ((keys, velocity) <- ways) {
      val camera = new FlyingCamera(Pga3dPoint(0, 0, 0))
      camera.fly(held(keys*), dt = 0.5)
      assert(isNear(camera.velocity, velocity) && isNear(camera.position - Pga3dPoint(0, 0, 0), velocity * 0.5), keys.toString)
    }
  }

  test("the right button captures the mouse and turns: right to the right, up to the top, never over it; without it the mouse is free") {
    val camera = new FlyingCamera(Pga3dPoint(0, 0, 0))
    val input = new FrameInput
    input.dx = 100
    input.dy = -50
    camera.fly(input, dt = 0.01)
    assert(camera.yaw == 0 && camera.pitch == 0 && !input.capturesMouse)

    input.mouseButtons.set(GLFW_MOUSE_BUTTON_RIGHT, isDown = true)
    camera.fly(input, dt = 0.01)
    assert(Math.abs(camera.yaw - 0.2) < 1e-12 && Math.abs(camera.pitch - 0.1) < 1e-12 && input.capturesMouse)
    assert(camera.forward.antiDotI(Pga3dVector(-1, 0, 0)) > 0 && camera.forward.y > 0)
    input.dy = -1e6
    camera.fly(input, dt = 0.01)
    assert(camera.pitch < Math.PI / 2 && camera.pose.axisY.y > 0)
  }

  test("one that holds the mouse turns without a button; Esc and a loss of the focus let it go, a click takes it again and is no click of the game; `turn` leaves it where it is") {
    val camera = new FlyingCamera(Pga3dPoint(0, 0, 0), holdsMouse = true)
    val input = held(GLFW_KEY_W)
    input.isMouseInside = false

    def left(isDown: Boolean): Unit = input.mouseButtons.set(GLFW_MOUSE_BUTTON_LEFT, isDown)

    def turnsBy(change: => Unit): Boolean = {
      input.begin()
      change
      input.dx = 100
      val before = camera.yaw
      camera.turn(input)
      assert(input.capturesMouse == (camera.yaw != before))
      camera.yaw != before
    }

    assert(!turnsBy(input.isFocused = false) && !turnsBy(input.isFocused = true) && !camera.hasMouse)
    assert(turnsBy(input.isMouseInside = true) && Math.abs(camera.yaw - 0.2) < 1e-12 && camera.hasMouse)
    assert(!turnsBy(input.isFocused = false) && !turnsBy(input.isFocused = true) && !turnsBy(()))
    // the click comes before the focus or after it
    assert(!turnsBy { input.isFocused = false; left(isDown = true) } && turnsBy(input.isFocused = true))
    assert(!turnsBy(input.keys.set(GLFW_KEY_ESCAPE, isDown = true)) && !turnsBy(input.keys.set(GLFW_KEY_ESCAPE, isDown = false)))
    for (_ <- 0 until 3) {
      assert(turnsBy(left(isDown = true)))
      assert(!input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT) && !input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT))
    }
    assert(turnsBy(left(isDown = false)) && turnsBy(left(isDown = true)) && input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT) && turnsBy(left(isDown = false)))
    // panels: free while they are open, turned with the right button, and held again after them though Esc and a click came between
    assert(!turnsBy(input.needsPointer = true) && !turnsBy(input.keys.set(GLFW_KEY_ESCAPE, isDown = true)))
    assert(turnsBy(input.mouseButtons.set(GLFW_MOUSE_BUTTON_RIGHT, isDown = true)) && !turnsBy(input.mouseButtons.set(GLFW_MOUSE_BUTTON_RIGHT, isDown = false)))
    assert(turnsBy(input.needsPointer = false))
    assert(!turnsBy { input.needsPointer = true; input.isFocused = false } && !turnsBy(input.isFocused = true) && !turnsBy(input.needsPointer = false) && turnsBy(left(isDown = true)))
    assert(isNear(camera.position - Pga3dPoint(0, 0, 0), Pga3dVector.zero))
    camera.fly(input, dt = 0.1)
    assert(!isNear(camera.position - Pga3dPoint(0, 0, 0), Pga3dVector.zero) && input.capturesMouse)
  }

  test("the wheel changes the speed, four steps double it; it stays above zero") {
    val camera = new FlyingCamera(Pga3dPoint(0, 0, 0))
    val input = new FrameInput
    input.wheel = 4
    camera.fly(input, dt = 0.01)
    assert(Math.abs(camera.speed - 20) < 1e-9)
    input.wheel = -1000
    camera.fly(input, dt = 0.01)
    assert(camera.speed > 0)
  }

  test("it looks at a place") {
    val camera = new FlyingCamera(Pga3dPoint(3, 4, 5))
    val place = Pga3dPoint(-7, 1, -9)
    camera.lookAt(place)
    assert(isNear(camera.forward, (place - camera.position).normalizedByNorm))
  }
}
