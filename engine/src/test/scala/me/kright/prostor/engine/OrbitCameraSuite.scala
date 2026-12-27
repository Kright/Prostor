package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.{OrbitCamera, OrbitSide, OrbitView}
import me.kright.prostor.view.{DisplayArea, Displays}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class OrbitCameraSuite extends AnyFunSuite {
  private val first = OrbitView(Pga3dPoint(1, 2, 3), distance = 5, yaw = 0.4, pitch = -0.3)
  private val height = 720
  private val dt = 0.01

  private def isNear(a: Pga3dVector, b: Pga3dVector, error: Double = 1e-9): Boolean = (a - b).norm < error

  private def isNear(a: OrbitView, b: OrbitView): Boolean = (a.target - b.target).norm < 1e-9 && Math.abs(a.distance - b.distance) < 1e-9 &&
    Math.abs(Math.IEEEremainder(a.yaw - b.yaw, 2 * Math.PI)) < 1e-9 && Math.abs(a.pitch - b.pitch) < 1e-9

  private def assertAt(camera: OrbitCamera, wanted: OrbitView): Unit = assert(isNear(camera.view, wanted), camera.view)

  /** a turn of the loop: what is down now, and how far the mouse goes */
  private def turn(camera: OrbitCamera, input: FrameInput, keys: Seq[Int] = Nil, buttons: Seq[Int] = Nil, dx: Double = 0, dy: Double = 0, wheel: Double = 0, dt: Double = dt): Unit = {
    input.begin()
    for (key <- 0 until input.keys.count) input.keys.set(key, keys.contains(key))
    for (button <- 0 until input.mouseButtons.count) input.mouseButtons.set(button, buttons.contains(button))
    input.dx = dx
    input.dy = dy
    input.x += dx
    input.y += dy
    input.wheel = wheel
    camera.follow(input, dt, height)
  }

  /** pressed and let go, and the glide is over */
  private def press(camera: OrbitCamera, keys: Int*): Unit = {
    val input = new FrameInput
    turn(camera, input, keys)
    turn(camera, input, dt = 1)
  }

  private def dragged(buttons: Seq[Int], keys: Seq[Int], dx: Double, dy: Double, change: OrbitCamera => Unit = _ => ()): (camera: OrbitCamera, input: FrameInput) = {
    val (camera, input) = (new OrbitCamera(first), new FrameInput)
    change(camera)
    turn(camera, input, keys, buttons, dx = 30, dy = 40)
    assertAt(camera, first)
    for (_ <- 0 until 10) turn(camera, input, keys, buttons, dx = dx / 10, dy = dy / 10)
    (camera = camera, input = input)
  }

  private val middle = Seq(GLFW_MOUSE_BUTTON_MIDDLE)

  test("the point is in the middle of the picture, so far ahead, the top of the picture up, from straight above and below too") {
    for (yaw <- ArraySeq(-3.0, 0.0, 1.0, Math.PI); pitch <- ArraySeq(-Math.PI / 2, -1.0, 0.0, 1.2, Math.PI / 2)) {
      val view = OrbitView(Pga3dPoint(1e5, 3, -7), 12, yaw, pitch)
      assert(isNear(view.eye + view.pose.axisZ * 12 - view.target, Pga3dVector.zero))
      assert(view.pose.axisX.y == 0 || Math.abs(view.pose.axisX.y) < 1e-15)
      assert(view.pose.axisY.y > -1e-15)
      if (Math.abs(pitch) < 1.5) assert(isNear(OrbitView.looking(view.eye, view.target), view))
    }
  }

  test("the middle button goes round: the thing turns with the mouse, and from above no further; the mouse is held meanwhile") {
    val (camera, input) = dragged(middle, Nil, dx = 100, dy = 50)
    assertAt(camera, first.copy(yaw = 0.4 + 0.7, pitch = -0.3 - 0.35))
    assert(input.capturesMouse)
    val front = first.target - first.forward
    val shown = camera.view.pose
    assert((front - camera.view.target).antiDotI(-shown.axisX) > 0 && (front - camera.view.target).antiDotI(shown.axisY) < 0)
    turn(camera, input, buttons = middle, dy = 1e5)
    assert(camera.view.pitch == -Math.PI / 2)
    turn(camera, input, dx = 100)
    assert(!input.capturesMouse && camera.view.pitch == -Math.PI / 2 && Math.abs(camera.view.yaw - 1.1) < 1e-9)
  }

  test("with Shift it goes aside, and the point goes with the mouse to the pixel") {
    val (camera, _) = dragged(middle, Seq(GLFW_KEY_LEFT_SHIFT), dx = 60, dy = -35)
    val view = Displays.single(camera.fovY, 16.0 / 9).viewpoint(camera.pose, ArraySeq(DisplayArea(0, 0, 1280, height)))
    val at = view.onDisplay(first.target).nn
    assert(Math.abs(at.x * 1280 - 640 - 60) < 1e-6 && Math.abs(at.y * height - 360 + 35) < 1e-6)
    assert(isNear(camera.view.forward, first.forward) && camera.view.distance == first.distance)
  }

  test("the wheel comes 1.2 times nearer for each step, Ctrl and the middle button by the mouse; it comes never to the point itself") {
    val (camera, input) = (new OrbitCamera(first), new FrameInput)
    turn(camera, input, wheel = 2)
    assertAt(camera, first.copy(distance = 5 / 1.44))
    turn(camera, input, wheel = -1)
    assertAt(camera, first.copy(distance = 5 / 1.2))
    turn(camera, input, wheel = 1e4)
    assert(camera.view.distance > 0)
    assertAt(dragged(middle, Seq(GLFW_KEY_RIGHT_CONTROL), dx = 0, dy = -150).camera, first.copy(distance = 2.5))
  }

  test("numpad 1, 3 and 7 look from +z, +x and +y, with Ctrl from the other side; 9 from the opposite side of any") {
    val ways = ArraySeq(GLFW_KEY_KP_1 -> Pga3dVector(0, 0, 1), GLFW_KEY_KP_3 -> Pga3dVector(1, 0, 0), GLFW_KEY_KP_7 -> Pga3dVector(0, 1, 0))
    for ((key, eye) <- ways; isCtrl <- ArraySeq(false, true)) {
      val camera = new OrbitCamera(first)
      press(camera, (if (isCtrl) Seq(GLFW_KEY_LEFT_CONTROL, key) else Seq(key)) *)
      val side = eye * (if (isCtrl) -5 else 5)
      assert(isNear(camera.view.eye - first.target, side) && camera.view.target == first.target)
      if (key == GLFW_KEY_KP_7) assert(isNear(-camera.pose.axisX, Pga3dVector(1, 0, 0)) && isNear(camera.pose.axisY, Pga3dVector(0, 0, if (isCtrl) 1 else -1)))
      press(camera, GLFW_KEY_KP_9)
      assert(isNear(camera.view.eye - first.target, -side))
    }
    val camera = new OrbitCamera(first)
    press(camera, GLFW_KEY_KP_9)
    assertAt(camera, first.copy(yaw = 0.4 + Math.PI))
  }

  test("numpad 4 and 6 go round by 15 degrees to the left and right, 8 and 2 up and down, with Ctrl aside; two quick presses add up") {
    val step = Math.toRadians(15)
    val right = -first.pose.axisX
    val aside = 0.05 * 2 * 5 * Math.tan(0.5)
    val wanted = ArraySeq(GLFW_KEY_KP_6 -> right, GLFW_KEY_KP_4 -> -right, GLFW_KEY_KP_8 -> first.pose.axisY, GLFW_KEY_KP_2 -> -first.pose.axisY)
    for ((key, way) <- wanted) {
      val camera = new OrbitCamera(first)
      press(camera, key)
      assert(isNear((camera.view.eye - first.eye).normalizedByNorm, way, 0.14) && camera.view.target == first.target)
      assert(Math.abs(camera.view.forward.antiDotI(first.forward) - Math.cos(step)) < (if (way.y.abs < 0.5) 0.01 else 1e-9))
      val other = new OrbitCamera(first)
      press(other, GLFW_KEY_LEFT_CONTROL, key)
      assert(isNear(other.view.target - first.target, way * aside) && isNear(other.view.forward, first.forward))
    }
    val (camera, input) = (new OrbitCamera(first), new FrameInput)
    turn(camera, input, Seq(GLFW_KEY_KP_4))
    turn(camera, input)
    turn(camera, input, Seq(GLFW_KEY_KP_4))
    turn(camera, input, dt = 1)
    assertAt(camera, first.copy(yaw = 0.4 + 2 * step))
  }

  test("numpad + and - come nearer and go farther by a step of the wheel") {
    val camera = new OrbitCamera(first)
    press(camera, GLFW_KEY_KP_ADD)
    assertAt(camera, first.copy(distance = 5 / 1.2))
    press(camera, GLFW_KEY_KP_SUBTRACT)
    assertAt(camera, first)
  }

  test("`.` of the numpad and Home show the whole of what is chosen and of all, from where the camera looks; a point is only looked at, and nothing is asked for before") {
    val camera = new OrbitCamera(first)
    press(camera, GLFW_KEY_HOME)
    press(camera, GLFW_KEY_KP_DECIMAL)
    assertAt(camera, first)
    var questions = 0
    camera.all = () => {
      questions += 1
      Pga3dAABB(Pga3dPoint(-10, 0, -10), Pga3dPoint(10, 4, 30))
    }
    camera.chosen = () => Pga3dAABB(Pga3dPoint(7, 7, 7), Pga3dPoint(7, 7, 7))
    press(camera, GLFW_KEY_HOME)
    assert(questions == 1 && camera.view.target == Pga3dPoint(0, 2, 10) && isNear(camera.view.forward, first.forward))
    val view = Displays.single(camera.fovY, 1).viewpoint(camera.pose, ArraySeq(DisplayArea(0, 0, 100, 100)))
    val corners = camera.all().nn.vertices.map(view.onDisplay(_).nn)
    assert(corners.forall(at => at.x > 0 && at.x < 1 && at.y > 0 && at.y < 1) && corners.exists(at => Math.abs(at.x - 0.5) > 0.25))
    val far = camera.view.distance
    press(camera, GLFW_KEY_KP_DECIMAL)
    assert(camera.view.target == Pga3dPoint(7, 7, 7) && camera.view.distance == far)
  }

  test("a change by a key glides for 0.2 seconds, however many frames that is, the shorter way round, slow at its ends") {
    def after(seconds: Double, frames: Int): OrbitView = {
      val (camera, input) = (new OrbitCamera(first.copy(yaw = 3)), new FrameInput)
      for (i <- 0 until frames) turn(camera, input, if (i == 0) Seq(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_KP_3) else Nil, dt = seconds / frames)
      camera.view
    }

    val whole = 1.5 * Math.PI - 3
    for (frames <- ArraySeq(1, 7, 60)) {
      assert(isNear(after(0.1, frames), first.copy(yaw = 3 + whole / 2, pitch = -0.15)))
      assert(Math.abs(after(0.02, frames).yaw - 3 - 0.028 * whole) < 1e-9)
      assert(isNear(after(0.21, frames), first.copy(yaw = 3 + whole, pitch = 0)))
    }
  }

  test("the mouse in the midst of a glide neither stops it nor makes a jump") {
    val (camera, input) = (new OrbitCamera(first), new FrameInput)
    turn(camera, input, Seq(GLFW_KEY_KP_1), dt = 0.1)
    turn(camera, input, wheel = 1, dt = 0)
    assertAt(camera, OrbitView(first.target, 5 / 1.2, yaw = (0.4 + Math.PI) / 2, pitch = -0.15))
    turn(camera, input, dt = 1)
    assertAt(camera, OrbitView(first.target, 5 / 1.2, yaw = Math.PI))
  }

  test("Alt with the left button is the middle one if the program wants it, and that press is nobody else's") {
    val alt = Seq(GLFW_KEY_LEFT_ALT)
    val left = Seq(GLFW_MOUSE_BUTTON_LEFT)
    assertAt(dragged(left, alt, dx = 100, dy = 0).camera, first)
    val (camera, input) = dragged(left, alt, dx = 100, dy = 0, _.emulatesMiddleButton = true)
    assertAt(camera, first.copy(yaw = 1.1))
    assert(!input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT))
    turn(camera, input, alt, dx = 100)
    assertAt(camera, first.copy(yaw = 1.1))
    assertAt(dragged(left, alt :+ GLFW_KEY_LEFT_CONTROL, dx = 0, dy = -150, _.emulatesMiddleButton = true).camera, first.copy(distance = 2.5))
    assertAt(dragged(left, Nil, dx = 100, dy = 0, _.emulatesMiddleButton = true).camera, first)
  }

  test("digits are those of the numpad if the program wants it") {
    for ((key, numpad) <- ArraySeq(GLFW_KEY_1 -> GLFW_KEY_KP_1, GLFW_KEY_3 -> GLFW_KEY_KP_3, GLFW_KEY_8 -> GLFW_KEY_KP_8, GLFW_KEY_MINUS -> GLFW_KEY_KP_SUBTRACT, GLFW_KEY_EQUAL -> GLFW_KEY_KP_ADD, GLFW_KEY_PERIOD -> GLFW_KEY_KP_DECIMAL)) {
      val cameras = ArraySeq.fill(3)(new OrbitCamera(first))
      cameras.foreach(_.chosen = () => Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(1, 1, 1)))
      press(cameras(0), key)
      assertAt(cameras(0), first)
      cameras(1).emulatesNumpad = true
      press(cameras(1), key)
      press(cameras(2), numpad)
      assert(isNear(cameras(1).view, cameras(2).view) && !isNear(cameras(1).view, first))
    }
  }

  test("Shift+` flies from the same eye by the same look; a click stays there with the point as far ahead, and is nobody else's; Esc and the right button glide back") {
    val shift = Seq(GLFW_KEY_LEFT_SHIFT, GLFW_KEY_GRAVE_ACCENT)

    def flown(): (camera: OrbitCamera, input: FrameInput) = {
      val (camera, input) = (new OrbitCamera(first), new FrameInput)
      turn(camera, input, shift)
      assert(camera.isFlying)
      assertAt(camera, first)
      assert(isNear(camera.pose.axisZ, first.pose.axisZ) && (camera.pose.origin - first.pose.origin).norm < 1e-9)
      turn(camera, input, Seq(GLFW_KEY_W), dt = 1)
      assert(isNear(camera.view.eye - first.eye, first.forward * camera.flying.speed) && input.capturesMouse)
      turn(camera, input, dx = 100)
      assert(Math.abs(camera.view.yaw - 0.6) < 1e-9)
      (camera = camera, input = input)
    }

    for (key <- ArraySeq(GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER, -1)) {
      val (camera, input) = flown()
      val before = camera.view
      turn(camera, input, if (key < 0) Nil else Seq(key), if (key < 0) Seq(GLFW_MOUSE_BUTTON_LEFT) else Nil)
      assertAt(camera, before)
      assert(!camera.isFlying && !input.capturesMouse && camera.view.distance == 5 && !input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT))
      turn(camera, input, dt = 1)
      assertAt(camera, before)
    }
    for (key <- ArraySeq(GLFW_KEY_ESCAPE, -1)) {
      val (camera, input) = flown()
      val before = camera.view
      turn(camera, input, if (key < 0) Nil else Seq(key), if (key < 0) Seq(GLFW_MOUSE_BUTTON_RIGHT) else Nil)
      assertAt(camera, before)
      assert(!camera.isFlying && !input.capturesMouse && !input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_RIGHT))
      turn(camera, input, dt = 0.1)
      assert(!isNear(camera.view, before) && !isNear(camera.view, first))
      turn(camera, input, dt = 0.1)
      assertAt(camera, first)
      turn(camera, input, shift)
      turn(camera, input, dx = 100)
      assert(input.capturesMouse && Math.abs(camera.view.yaw - 0.6) < 1e-9)
    }
    val (camera, input) = flown()
    turn(camera, input, shift)
    assert(!camera.isFlying && !isNear(camera.view, first))
  }

  test("while keys move a thing the digits are not the camera's, nor is the wheel") {
    val (camera, input) = (new OrbitCamera(first), new FrameInput)
    camera.emulatesNumpad = true
    input.areKeysTaken = true
    turn(camera, input, Seq(GLFW_KEY_1, GLFW_KEY_KP_3, GLFW_KEY_HOME), middle, dx = 50, wheel = 1)
    turn(camera, input, Seq(GLFW_KEY_1, GLFW_KEY_KP_3, GLFW_KEY_HOME), middle, dx = 50, wheel = 1)
    assertAt(camera, first)
    assert(!input.capturesMouse)
  }

  test("a view of the program's own is taken at once or by a glide, in a flight too") {
    val (camera, input) = (new OrbitCamera(first), new FrameInput)
    val other = OrbitView(Pga3dPoint(9, 9, 9), 2)
    turn(camera, input, Seq(GLFW_KEY_LEFT_SHIFT, GLFW_KEY_GRAVE_ACCENT))
    camera.view = other
    assert(camera.view == other && !camera.isFlying)
    camera.glideTo(first)
    turn(camera, input, dt = 0.1)
    assertAt(camera, other.mixed(first, 0.5))
    turn(camera, input, dt = 0.1)
    assert(camera.view == first)
    assert(camera.pose == first.pose && Placement(camera.pose).pose.origin == camera.pose.origin)
  }

  private def isOrthographicAfter(camera: OrbitCamera, keys: Int*): Boolean = {
    press(camera, keys*)
    camera.isOrthographic
  }

  test("numpad 5 switches the perspective, and the view stays; a view of one's own stays without it, however it turns, comes nearer and goes aside") {
    val camera = new OrbitCamera(first)
    assert(!camera.isOrthographic && isOrthographicAfter(camera, GLFW_KEY_KP_5))
    assertAt(camera, first)
    for (key <- ArraySeq(GLFW_KEY_KP_4, GLFW_KEY_KP_8, GLFW_KEY_KP_ADD, GLFW_KEY_HOME)) assert(isOrthographicAfter(camera, key))
    assert(!isOrthographicAfter(camera, GLFW_KEY_KP_5))
  }

  test("a view along an axis is without perspective until it is turned, if the program lets it change by itself") {
    for (key <- ArraySeq(GLFW_KEY_KP_1, GLFW_KEY_KP_3, GLFW_KEY_KP_7)) {
      val camera = new OrbitCamera(first)
      assert(isOrthographicAfter(camera, key))
      for (stays <- ArraySeq(GLFW_KEY_KP_9, GLFW_KEY_KP_ADD, GLFW_KEY_HOME)) assert(isOrthographicAfter(camera, stays))
      camera.slide(0.1, 0.2)
      assert(camera.isOrthographic && !isOrthographicAfter(camera, GLFW_KEY_KP_4))
      camera.look(OrbitSide.Left)
      turn(camera, new FrameInput, buttons = middle, dt = 1)
      assert(camera.isOrthographic)

      camera.changesPerspective = false
      assert(isOrthographicAfter(camera, GLFW_KEY_KP_4) && !isOrthographicAfter(camera, GLFW_KEY_KP_5) && !isOrthographicAfter(camera, key))
    }
  }

  test("each side is seen along its axis, has its name again, and an opposite") {
    val axes = Seq(Pga3dVector(1, 0, 0), Pga3dVector(0, 1, 0), Pga3dVector(0, 0, 1))
    for (side <- OrbitSide.values) {
      val camera = new OrbitCamera(first)
      assert(OrbitSide.of(camera.view) == null)
      camera.look(side)
      turn(camera, new FrameInput, dt = 1)
      assert(isNear(camera.view.forward, axes(side.axis) * -side.sign.toDouble) && camera.view.target == first.target && camera.view.distance == first.distance)
      assert(OrbitSide.of(camera.view) == side && side.opposite.opposite == side && isNear(first.copy(yaw = side.opposite.yaw, pitch = side.opposite.pitch).forward, camera.view.forward * -1.0))
    }
    assert(OrbitSide.of(first.copy(yaw = 0.3, pitch = -Math.PI / 2)) == OrbitSide.Top)
  }

  test("what the mouse and the keys do, a program does by a call") {
    val camera = new OrbitCamera(first)
    camera.turn(0.1, 0.2)
    assertAt(camera, first.copy(yaw = 0.5, pitch = -0.1))
    camera.approach(1)
    assert(camera.view.distance == 2.5)
    camera.slide(right = 1, up = 0)
    assert(Math.abs((camera.view.target - first.target).norm - 2 * 2.5 * Math.tan(0.5)) < 1e-9 && isNear((camera.view.target - first.target).normalizedByNorm, -camera.view.pose.axisX))
    camera.turn(0.1, 0, glides = true)
    assert(camera.view.yaw == 0.5)
    turn(camera, new FrameInput, dt = 1)
    assert(Math.abs(camera.view.yaw - 0.6) < 1e-9)

    val before = camera.view
    camera.beginFlight()
    camera.beginFlight()
    assert(camera.isFlying && (camera.view.eye - before.eye).norm < 1e-9)
    press(camera, GLFW_KEY_ESCAPE)
    assert(!camera.isFlying && (camera.view.eye - before.eye).norm < 1e-9)
  }
}
