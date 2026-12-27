package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.handle.{PlaceHandles, PlaceMotion, PlaceSteps}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.{DisplayArea, Displays, Viewpoint}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class PlaceKeysSuite extends AnyFunSuite {
  private val thing = Placement.at(1, 0.5, -2, yaw = 0.7, pitch = 0.2)
  private val start = thing.pose.origin

  private def looking(eye: Pga3dPoint, at: Pga3dPoint): Viewpoint =
    Displays.single(0.9, 16.0 / 9).viewpoint(Placement.looking(eye, at).pose, ArraySeq(DisplayArea(0, 0, 1280, 720)))

  /** the mouse is beside the thing */
  private def newHand(eye: Pga3dPoint = Pga3dPoint(3, 3, -8)): TestHand = {
    val hand = new TestHand(looking(eye, Pga3dPoint(0, 0, 0)), thing)
    hand.handles.byKeys = true
    val middle = hand.pixel(start)
    hand.move((x = middle.x + 250, y = middle.y))
    hand
  }

  private def movedBy(hand: TestHand): Pga3dVector = hand.thing.pose.origin - start

  private def assertMoved(hand: TestHand, by: Pga3dVector): Unit = assert((movedBy(hand) - by).norm < 1e-9, movedBy(hand))

  private def by(hand: TestHand, x: Double, y: Double): (x: Double, y: Double) = (x = hand.mouse.x + x, y = hand.mouse.y + y)

  test("G takes the thing as far as the mouse goes, in the plane of the picture") {
    val hand = newHand()
    val (from, view) = (hand.pixel(start), hand.viewpoint.groups(0).cameras(0))
    hand.press(GLFW_KEY_G)
    assertMoved(hand, Pga3dVector.zero)
    hand.move(by(hand, 120, -70))
    val to = hand.pixel(hand.thing.pose.origin)
    assert(Math.abs(to.x - from.x - 120) < 1e-6 && Math.abs(to.y - from.y + 70) < 1e-6)
    assert(Math.abs(movedBy(hand).antiDotI(view.axisForward)) < 1e-9 && movedBy(hand).norm > 0.5)
    assert(hand.handles.handle == null && hand.handles.isHeld)
  }

  test("a motion that is begun with the mouse far away goes as with the mouse beside the thing: no jump at first, and a turn and a scale by as much") {
    for (motion <- PlaceMotion.values) {
      val (near, far) = (newHand(), newHand())
      val beside = near.mouse
      far.move((x = 40, y = 5))
      near.handles.begin(motion, near.thing, near.viewpoint, near.input)
      far.handles.begin(motion, far.thing, far.viewpoint, far.input, mouseAt = beside)
      for ((x, y) <- Seq((0.0, 0.0), (30.0, 60.0), (-20.0, 10.0))) {
        near.move(by(near, x, y))
        far.move(by(far, x, y))
        if (x == 0) assert((far.thing.pose.origin - start).norm < 1e-9 && Math.abs(far.thing.scale - thing.scale) < 1e-9)
        assert((far.thing.pose.origin - near.thing.pose.origin).norm < 1e-9 && Math.abs(far.thing.scale - near.thing.scale) < 1e-9 && (far.thing.pose.axisX - near.thing.pose.axisX).norm < 1e-9)
      }
      assert(far.thing != thing, motion)
    }
  }

  test("X, Y and Z are the engine's, so that G Y lifts; the second press takes the axis of the thing, the third none; another letter begins anew") {
    val keys = ArraySeq(GLFW_KEY_X, GLFW_KEY_Y, GLFW_KEY_Z)
    val axesOfWorld = ArraySeq(Pga3dVector(1, 0, 0), Pga3dVector(0, 1, 0), Pga3dVector(0, 0, 1))
    val axesOfThing = ArraySeq(thing.pose.axisX, thing.pose.axisY, thing.pose.axisZ)
    for ((key, number) <- keys.zipWithIndex; ofThing <- ArraySeq(false, true)) {
      val hand = newHand()
      hand.handles.ofThing = ofThing
      val (first, second) = if (ofThing) (axesOfThing, axesOfWorld) else (axesOfWorld, axesOfThing)
      hand.press(GLFW_KEY_G, key, GLFW_KEY_2)
      assertMoved(hand, first(number) * 2)
      hand.press(key)
      assertMoved(hand, second(number) * 2)
      hand.press(key)
      assertMoved(hand, Pga3dVector(2, 0, 0))
      val next = (number + 1) % 3
      hand.press(key, keys(next))
      assertMoved(hand, first(next) * 2)
    }
  }

  test("G X goes along the axis with the mouse, and the thing stays under it as well as the axis lets it") {
    val hand = newHand()
    val (from, to) = (hand.pixel(start), hand.pixel(start + Pga3dVector(1.5, 0, 0)))
    hand.press(GLFW_KEY_G, GLFW_KEY_X)
    hand.move(by(hand, to.x - from.x, to.y - from.y))
    assert((movedBy(hand) - Pga3dVector(1.5, 0, 0)).norm < 1e-6)
  }

  test("Shift with a letter moves in the plane without that axis; a number goes along its first axis") {
    val hand = newHand()
    val (from, to) = (hand.pixel(start), hand.pixel(start + Pga3dVector(1, 0, 0.7)))
    hand.press(GLFW_KEY_G)
    hand.pressWith(GLFW_KEY_LEFT_SHIFT)(GLFW_KEY_Y)
    hand.move(by(hand, to.x - from.x, to.y - from.y))
    assert((movedBy(hand) - Pga3dVector(1, 0, 0.7)).norm < 1e-6)
    assert(hand.handles.text == "D: x 1.000  y 0.000  z 0.700 m without y")
    hand.pressWith(GLFW_KEY_LEFT_SHIFT)(GLFW_KEY_Y)
    assert(Math.abs(movedBy(hand).antiDotI(thing.pose.axisY)) < 1e-9)
    hand.pressWith(GLFW_KEY_RIGHT_SHIFT)(GLFW_KEY_X)
    hand.press(GLFW_KEY_3)
    assertMoved(hand, Pga3dVector(0, 3, 0))
  }

  test("digits, a point and a minus are the amount, of either part of the keyboard; Backspace takes them away one by one, and then the mouse leads again") {
    val hand = newHand()
    hand.press(GLFW_KEY_G, GLFW_KEY_X)
    hand.move(by(hand, 90, 0))
    val byMouse = movedBy(hand)
    hand.press(GLFW_KEY_1, GLFW_KEY_PERIOD, GLFW_KEY_KP_5)
    assertMoved(hand, Pga3dVector(1.5, 0, 0))
    assert(hand.handles.amount == 1.5 && hand.handles.text == "D: [1.5] m along x")
    hand.move(by(hand, -300, 40))
    assertMoved(hand, Pga3dVector(1.5, 0, 0))
    hand.move(by(hand, 300, -40))
    hand.press(GLFW_KEY_KP_SUBTRACT)
    assertMoved(hand, Pga3dVector(-1.5, 0, 0))
    hand.press(GLFW_KEY_KP_DECIMAL, GLFW_KEY_BACKSPACE, GLFW_KEY_BACKSPACE)
    assertMoved(hand, Pga3dVector(-1, 0, 0))
    hand.press(GLFW_KEY_MINUS)
    assertMoved(hand, Pga3dVector(1, 0, 0))
    hand.press(GLFW_KEY_BACKSPACE)
    assert(movedBy(hand) == byMouse && byMouse.norm > 0.5)
    hand.press(GLFW_KEY_MINUS, GLFW_KEY_BACKSPACE, GLFW_KEY_BACKSPACE)
    assert(movedBy(hand) == byMouse && hand.handles.isHeld)
  }

  test("R turns around the look with the mouse, which goes round the thing; a number is degrees with the clock, around an axis against it") {
    val hand = newHand()
    val middle = hand.pixel(start)
    val camera = hand.viewpoint.groups(0).cameras(0)
    val shown = start + camera.axisRight * 0.01

    def isAt(place: Pga3dPoint, wanted: Pga3dVector): Boolean = ((place - start) - wanted * 0.01).norm < 1e-6

    def nowOf(point: Pga3dPoint): Pga3dPoint = start + hand.thing.pose.bulk.geometric(thing.pose.bulk.reverse).sandwich(point - start)

    hand.press(GLFW_KEY_R)
    hand.move((x = middle.x, y = middle.y + 100))
    assert(isAt(nowOf(shown), -camera.axisUp) && (hand.thing.pose.origin - start).norm < 1e-12)
    for (i <- 2 to 5) hand.move((x = middle.x + 100 * Math.cos(i * Math.PI / 2), y = middle.y + 100 * Math.sin(i * Math.PI / 2)))
    assert(Math.abs(hand.handles.amount - 2.5 * Math.PI) < 1e-9 && hand.handles.text == "Rotation: 450.00°")
    hand.press(GLFW_KEY_9, GLFW_KEY_0)
    assert(isAt(nowOf(shown), -camera.axisUp))
    hand.press(GLFW_KEY_Y)
    assert((nowOf(start + Pga3dVector(0, 0, 1)) - start - Pga3dVector(1, 0, 0)).norm < 1e-9)
    assert(hand.handles.text == "Rotation: [90]° around y")
  }

  test("without perspective the thing stays under the mouse to the pixel, by G, along an axis and in a plane, however far it goes") {
    for (keys <- ArraySeq(Seq(GLFW_KEY_G), Seq(GLFW_KEY_G, GLFW_KEY_X), Seq(GLFW_KEY_G, GLFW_KEY_Z)); times <- ArraySeq(1, 50)) {
      val hand = newHand()
      hand.viewpoint = hand.viewpoint.fromAfar(9)
      val from = hand.pixel(start)
      hand.press(keys*)
      val by = hand.pixel(start + Pga3dVector(if (keys.contains(GLFW_KEY_Z)) 0 else times, 0, if (keys.contains(GLFW_KEY_X)) 0 else times))
      hand.move((x = hand.mouse.x + by.x - from.x, y = hand.mouse.y + by.y - from.y))
      val to = hand.pixel(hand.thing.pose.origin)
      assert(Math.hypot(to.x - by.x, to.y - by.y) < 0.05 * times, s"$to, $by")
    }
  }

  test("a thing turned around an axis follows the mouse from either end of it") {
    for (eye <- ArraySeq(Pga3dPoint(3, 3, -8), Pga3dPoint(3, 3, 8))) {
      val hand = newHand(eye)
      val middle = hand.pixel(start)
      hand.press(GLFW_KEY_R, GLFW_KEY_Z)
      hand.move((x = middle.x, y = middle.y + 100))
      assert(Math.abs(hand.handles.amount - (if (eye.z < 0) Math.PI / 2 else -Math.PI / 2)) < 1e-9)
    }
  }

  test("S scales by how far the mouse is from the thing; a size of zero and below changes nothing, letters neither") {
    val hand = newHand()
    val middle = hand.pixel(start)
    hand.press(GLFW_KEY_S)
    hand.move((x = middle.x, y = middle.y + 505))
    assert(Math.abs(hand.thing.scale - 2) < 1e-9 && hand.handles.text == "Scale: 2.000")
    hand.move((x = middle.x, y = middle.y))
    assert(hand.thing.scale > 0.01 && hand.thing.scale < 0.05)
    hand.press(GLFW_KEY_X, GLFW_KEY_3)
    assert(hand.thing.scale == 3 && hand.thing.pose == thing.pose)
    hand.press(GLFW_KEY_MINUS)
    assert(hand.thing == thing)
    hand.press(GLFW_KEY_BACKSPACE, GLFW_KEY_0)
    assert(hand.thing == thing)
  }

  test("Ctrl goes by the steps, with Shift too by finer ones; Shift alone takes a tenth of the way and lets go without a jump") {
    val hand = newHand()
    val (from, to) = (hand.pixel(start), hand.pixel(start + Pga3dVector(2.26, 0, 0)))
    val way = (x = to.x - from.x, y = to.y - from.y)
    hand.press(GLFW_KEY_G, GLFW_KEY_X)
    val begin = hand.mouse
    hand.move((x = begin.x + way.x, y = begin.y + way.y), GLFW_KEY_LEFT_CONTROL)
    assertMoved(hand, Pga3dVector(2, 0, 0))
    val finely = newHand()
    finely.press(GLFW_KEY_G, GLFW_KEY_X)
    finely.move((x = begin.x + 10 * way.x, y = begin.y + 10 * way.y), GLFW_KEY_RIGHT_CONTROL, GLFW_KEY_LEFT_SHIFT)
    assertMoved(finely, Pga3dVector(2.3, 0, 0))
    finely.move(finely.mouse, GLFW_KEY_LEFT_SHIFT)
    assert(Math.abs(movedBy(finely).x - 2.26) < 1e-6)
    val before = movedBy(finely)
    finely.move(finely.mouse)
    assert((movedBy(finely) - before).norm < 1e-9)
    assert(PlaceSteps().finer == PlaceSteps(metres = 0.1, turn = Math.toRadians(1), scale = 0.01))
  }

  test("G, R and S go over to one another from the place that was at the start") {
    val hand = newHand()
    hand.press(GLFW_KEY_G)
    hand.move(by(hand, 100, 100))
    hand.press(GLFW_KEY_R)
    assert(hand.thing == thing && hand.handles.isHeld)
    hand.press(GLFW_KEY_Y, GLFW_KEY_3, GLFW_KEY_0, GLFW_KEY_S)
    assert(hand.thing == thing)
    hand.press(GLFW_KEY_2, GLFW_KEY_G)
    assert(hand.thing == thing)
    hand.press(GLFW_KEY_2, GLFW_KEY_ENTER)
    assertMoved(hand, Pga3dVector(0, 2, 0))
    assert(hand.handles.before == thing)
  }

  test("a click, Enter and Space keep the place, and that is one step of undo, the same as by the arrow; the click is nobody else's") {
    val byArrow = newHand()
    val taken = start + Pga3dVector(1.1 * byArrow.radius, 0, 0)
    byArrow.drag(byArrow.pixel(taken))
    byArrow.turn(byArrow.pixel(taken + Pga3dVector(1.2, 0, 0)), isDown = true, GLFW_KEY_LEFT_CONTROL)
    byArrow.letGo()
    assert(byArrow.handles.isDone)

    for (key <- ArraySeq(GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER, GLFW_KEY_SPACE)) {
      val hand = newHand()
      hand.press(GLFW_KEY_G, GLFW_KEY_X, GLFW_KEY_1)
      assert(!hand.handles.isDone)
      hand.move(hand.mouse, key)
      assert(hand.handles.isDone && !hand.handles.isHeld && hand.handles.text.isEmpty)
      assert(hand.handles.before == byArrow.handles.before && hand.handles.place == byArrow.handles.place)
      hand.move(hand.mouse)
      assert(!hand.handles.isDone)
    }

    val hand = newHand()
    hand.press(GLFW_KEY_G, GLFW_KEY_X, GLFW_KEY_1)
    for (i <- 0 until 3) {
      hand.turn(hand.mouse, isDown = true)
      assert(hand.handles.isDone == (i == 0) && !hand.input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT) && !hand.input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT))
      assert(hand.input.areKeysTaken)
    }
    hand.letGo()
    assert(!hand.input.areKeysTaken && hand.thing == byArrow.thing)
  }

  test("Esc and the right button give the place back, and that is no step of undo; nor is a drag that ends where it began") {
    for (isByButton <- ArraySeq(false, true)) {
      val hand = newHand()
      hand.press(GLFW_KEY_R, GLFW_KEY_4, GLFW_KEY_5)
      assert(hand.thing != thing)
      hand.isRightDown = isByButton
      hand.move(hand.mouse, (if (isByButton) Nil else Seq(GLFW_KEY_ESCAPE)) *)
      assert(hand.thing == thing && !hand.handles.isHeld && !hand.handles.isDone)
      assert(!hand.input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_RIGHT))
    }
    val hand = newHand()
    hand.press(GLFW_KEY_G)
    hand.move(hand.mouse, GLFW_KEY_ENTER)
    assert(!hand.handles.isDone && !hand.handles.isHeld)
  }

  test("along an axis that points at the eye the mouse moves nothing, a number does") {
    val hand = newHand(eye = Pga3dPoint(start.x, start.y, -8))
    hand.viewpoint = looking(Pga3dPoint(start.x, start.y, -8), start)
    hand.press(GLFW_KEY_G, GLFW_KEY_Z)
    hand.move(by(hand, 200, 100))
    assertMoved(hand, Pga3dVector.zero)
    hand.press(GLFW_KEY_4)
    assertMoved(hand, Pga3dVector(0, 0, 4))
  }

  test("nothing begins without `byKeys`, with Ctrl, Alt or Shift, or while a camera has the mouse") {
    val hand = newHand()
    hand.handles.byKeys = false
    hand.press(GLFW_KEY_G)
    assert(!hand.handles.isHeld)
    hand.handles.byKeys = true
    for (held <- ArraySeq(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_RIGHT_ALT, GLFW_KEY_LEFT_SHIFT)) {
      hand.pressWith(held)(GLFW_KEY_S)
      assert(!hand.handles.isHeld)
    }
    hand.input.capturesMouse = true
    hand.press(GLFW_KEY_S)
    assert(!hand.handles.isHeld)
    hand.input.capturesMouse = false
    hand.press(GLFW_KEY_S)
    assert(hand.handles.isHeld)
  }

  test("a motion that the program begins goes on as after its key, whatever was pressed in that turn, and tells when it has ended") {
    for ((end, isKept) <- ArraySeq(GLFW_KEY_ENTER -> true, GLFW_KEY_ESCAPE -> false)) {
      val hand = newHand()
      hand.handles.byKeys = false
      hand.input.keys.set(GLFW_KEY_ENTER, isDown = true)
      hand.handles.begin(PlaceMotion.Move, thing, hand.viewpoint, hand.input)
      assert(hand.handles.isHeld && hand.input.areKeysTaken)
      intercept[IllegalArgumentException](hand.handles.begin(PlaceMotion.Turn, thing, hand.viewpoint, hand.input))
      hand.press(GLFW_KEY_Y, GLFW_KEY_2)
      assertMoved(hand, Pga3dVector(0, 2, 0))
      hand.move(hand.mouse, end)
      assert(!hand.handles.isHeld && hand.handles.isDone == isKept && hand.handles.before == thing)
      assertMoved(hand, Pga3dVector(0, if (isKept) 2 else 0, 0))
    }
  }

  test("a camera stays while keys move a thing, though S and the right button are among them") {
    val hand = newHand()
    val camera = new FlyingCamera(Pga3dPoint(0, 0, 0))
    hand.press(GLFW_KEY_G)
    hand.input.mouseButtons.set(GLFW_MOUSE_BUTTON_RIGHT, isDown = true)
    hand.input.keys.set(GLFW_KEY_S, isDown = true)
    hand.input.dx = 100
    camera.fly(hand.input, dt = 0.1)
    assert(camera.position == Pga3dPoint(0, 0, 0) && camera.yaw == 0)
  }

  test("several things are carried round their middle: they keep their distances, turn and grow with it; at the start each stands where it stood") {
    val others = ArraySeq(Placement.at(1, 0, 0), Placement.at(4, 0, 0, yaw = 0.4, scale = 2), Placement.at(1, 3, 3, pitch = 0.3))
    val middle = PlaceHandles.middle(FlatArray.from(others))
    assert((middle.pose.origin - Pga3dPoint(2, 1, 1)).norm < 1e-12 && middle.scale == 1 && (middle.pose.axisZ - others(2).pose.axisZ).norm < 1e-12)

    def moved(keys: Int*): (hand: TestHand, places: ArraySeq[Placement]) = {
      val hand = newHand()
      hand.thing = middle
      hand.press(keys*)
      (hand = hand, places = others.map(hand.handles.carried))
    }

    assert(moved(GLFW_KEY_G).places == others)
    for ((place, before) <- moved(GLFW_KEY_G, GLFW_KEY_Y, GLFW_KEY_2).places.zip(others)) {
      assert((place.pose.origin - before.pose.origin - Pga3dVector(0, 2, 0)).norm < 1e-12 && (place.pose.axisX - before.pose.axisX).norm < 1e-12)
    }
    val turned = moved(GLFW_KEY_R, GLFW_KEY_Y, GLFW_KEY_9, GLFW_KEY_0).places
    assert((turned(0).pose.origin - Pga3dPoint(1, 0, 2)).norm < 1e-9 && (turned(0).pose.axisZ - Pga3dVector(1, 0, 0)).norm < 1e-9)
    val grown = moved(GLFW_KEY_S, GLFW_KEY_3).places
    assert((grown(1).pose.origin - Pga3dPoint(8, -2, -2)).norm < 1e-9 && grown(1).scale == 6 && (grown(1).pose.axisX - others(1).pose.axisX).norm < 1e-12)
  }
}
