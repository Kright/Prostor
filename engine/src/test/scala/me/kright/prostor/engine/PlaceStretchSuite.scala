package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.handle.{HandleShapes, PlaceHandle}
import me.kright.prostor.view.{DisplayArea, Displays}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** sizes along the axes of a thing: by S with an axis, and by its sides */
class PlaceStretchSuite extends AnyFunSuite {
  private val wall = Pga3dVector(1, 2.5, 0.3)

  /** @param isAfar without perspective */
  private def newHand(thing: Placement, size: Pga3dVector | Null = null, isAfar: Boolean = false, eye: Pga3dPoint = Pga3dPoint(5, 6, -9)): TestHand = {
    val near = Displays.single(0.9, 16.0 / 9).viewpoint(Placement.looking(eye, Pga3dPoint(0, 1, 0)).pose, ArraySeq(DisplayArea(0, 0, 1280, 720)))
    val hand = new TestHand(if (isAfar) near.fromAfar((eye - Pga3dPoint(0, 1, 0)).norm) else near, thing)
    hand.handles.byKeys = true
    hand.handles.stretches = true
    hand.size = size
    hand.move((x = 900, y = 500))
    hand
  }

  private def isNear(a: Pga3dVector, b: Pga3dVector, error: Double = 1e-9): Boolean = (a - b).norm < error

  /** the middle of a side of a box that stands on a place */
  private def sideOf(place: Placement, size: Pga3dVector, axis: Int, isLess: Boolean): Pga3dPoint = {
    val (pose, sign) = (place.pose, if (isLess) -0.5 else 0.5)
    val middle = pose.origin + pose.axisY * (size.y / 2)
    if (axis == 0) middle + pose.axisX * (size.x * sign) else if (axis == 1) middle + pose.axisY * (size.y * sign) else middle + pose.axisZ * (size.z * sign)
  }

  private def pullOf(axis: Int, isLess: Boolean): PlaceHandle = PlaceHandle.at((if (isLess) PlaceHandle.PullLessX else PlaceHandle.PullX).ordinal + axis)

  test("S with an axis stretches along it by exactly what is typed, with Shift across it, and the place and its scale stay") {
    val place = Placement.at(1, 0, 2)
    for ((keys, expected, text) <- Seq(
      (Seq(GLFW_KEY_X, GLFW_KEY_1, GLFW_KEY_2), Pga3dVector(12, 2.5, 0.3), "Scale: [12] along x"),
      (Seq(GLFW_KEY_Y, GLFW_KEY_2), Pga3dVector(1, 5, 0.3), "Scale: [2] along y"),
      (Seq(GLFW_KEY_Z, GLFW_KEY_Z, GLFW_KEY_PERIOD, GLFW_KEY_5), Pga3dVector(1, 2.5, 0.15), "Scale: [.5] along z of the thing"),
      (Seq(GLFW_KEY_X, GLFW_KEY_3, GLFW_KEY_BACKSPACE, GLFW_KEY_BACKSPACE), wall, "Scale: 1.000 along x"),
      (Seq(GLFW_KEY_X, GLFW_KEY_0), wall, "Scale: [0] along x"))) {
      val hand = newHand(place)
      hand.press(GLFW_KEY_S +: keys *)
      assert(hand.handles.stretched(place, wall) == expected && hand.handles.place == place && hand.handles.text == text)
    }

    val hand = newHand(place)
    hand.press(GLFW_KEY_S)
    hand.pressWith(GLFW_KEY_LEFT_SHIFT)(GLFW_KEY_Y)
    hand.press(GLFW_KEY_4)
    assert(hand.handles.stretched(place, wall) == Pga3dVector(4, 2.5, 1.2) && hand.handles.text == "Scale: [4] without y")
    hand.press(GLFW_KEY_Y, GLFW_KEY_Y, GLFW_KEY_Y)
    assert(hand.handles.stretched(place, wall) == wall && hand.handles.place.scale == 4)
  }

  test("with the mouse a stretch follows its way from the thing, tells that it moves, ends as one step of undo, and Esc gives it back") {
    val place = Placement.at(0, 0, 0)
    val hand = newHand(place)
    val middle = hand.pixel(place.pose.origin)
    hand.move((x = middle.x + 95, y = middle.y))
    hand.press(GLFW_KEY_S, GLFW_KEY_X)
    assert(hand.move((x = middle.x + 195, y = middle.y)) && !hand.move((x = middle.x + 195, y = middle.y)))
    assert(isNear(hand.handles.stretched(place, wall), Pga3dVector(2, 2.5, 0.3)))
    hand.press(GLFW_KEY_ENTER)
    assert(!hand.handles.isHeld && isNear(hand.handles.stretched(place, wall), Pga3dVector(2, 2.5, 0.3)))

    hand.press(GLFW_KEY_S, GLFW_KEY_X, GLFW_KEY_3)
    assert(hand.turn(hand.mouse, isDown = false, GLFW_KEY_ENTER) == false && hand.handles.isDone)
    hand.press(GLFW_KEY_S, GLFW_KEY_X, GLFW_KEY_3)
    assert(hand.turn(hand.mouse, isDown = false, GLFW_KEY_ESCAPE) && !hand.handles.isDone && hand.handles.stretched(place, wall) == wall)
  }

  test("a turned thing takes its share of a stretch along the world: whole along it, none across, and is never askew") {
    val hand = newHand(Placement.id)
    hand.press(GLFW_KEY_S, GLFW_KEY_X, GLFW_KEY_3)
    val quarter = hand.handles.stretched(Placement.at(0, 0, 0, yaw = Math.PI / 2), wall)
    assert(isNear(quarter, Pga3dVector(1, 2.5, 0.9)))
    val half = hand.handles.stretched(Placement.at(0, 0, 0, yaw = Math.PI / 4), wall)
    assert(isNear(half, Pga3dVector(Math.sqrt(5), 2.5, 0.3 * Math.sqrt(5))))
  }

  test("several things are stretched about their middle: their places go apart along the axis alone") {
    val middle = Placement.at(2, 0, 1)
    val hand = newHand(middle)
    hand.press(GLFW_KEY_S, GLFW_KEY_X, GLFW_KEY_3)
    val (left, right) = (Placement.at(1, 0, 0), Placement.at(3, 0.5, 2, yaw = 1, scale = 2))
    assert(isNear(hand.handles.carried(left).pose.origin - Pga3dPoint(-1, 0, 0), Pga3dVector.zero) && isNear(hand.handles.carried(right).pose.origin - Pga3dPoint(5, 0.5, 2), Pga3dVector.zero))
    assert(hand.handles.carried(right).scale == 2 && isNear(hand.handles.carried(right).pose.axisX, right.pose.axisX))
    hand.press(GLFW_KEY_ESCAPE)
    hand.press(GLFW_KEY_S)
    hand.pressWith(GLFW_KEY_LEFT_SHIFT)(GLFW_KEY_X)
    hand.press(GLFW_KEY_3)
    assert(isNear(hand.handles.carried(left).pose.origin - Pga3dPoint(1, 0, -2), Pga3dVector.zero))
  }

  test("a side goes where the mouse takes it and the opposite one stays, on a thing that is turned too, without perspective too") {
    for (isAfar <- Seq(false, true); place <- Seq(Placement.id, Placement.at(1, 0.5, -1, yaw = 0.6, bank = 0.2)); axis <- 0 until 3; isLess <- Seq(false, true)) {
      val size = Pga3dVector(8, 7, 9)
      val hand = newHand(place, size, isAfar)
      val taken = sideOf(place, size, axis, isLess)
      val outwards = (taken - sideOf(place, size, axis, !isLess)).normalizedByNorm
      if (axis != 1 || !isLess) {
        hand.drag(hand.pixel(taken), hand.pixel(taken + outwards * 0.75))
        assert(hand.handles.handle == pullOf(axis, isLess))
        val now = hand.handles.stretched(place, size)
        assert(isNear(sideOf(hand.handles.place, now, axis, !isLess) - sideOf(place, size, axis, !isLess), Pga3dVector.zero, 1e-6), s"$axis $isLess")
        assert(isNear(sideOf(hand.handles.place, now, axis, isLess) - taken, outwards * 0.75, 1e-6))
      }
    }
  }

  test("with Ctrl a pulled side makes whole metres, never none; without it a side stops before it comes to nothing") {
    val (place, size) = (Placement.at(0.5, 0, 0), Pga3dVector(7.3, 6, 5))
    for (isAfar <- Seq(false, true)) {
      val hand = newHand(place, size, isAfar)
      val taken = sideOf(place, size, axis = 0, isLess = false)
      hand.drag(hand.pixel(taken))
      hand.turn(hand.pixel(taken + Pga3dVector(0.4, 0, 0)), isDown = true, GLFW_KEY_LEFT_CONTROL)
      assert(isNear(hand.handles.stretched(place, size), Pga3dVector(8, 6, 5)) && hand.handles.text == "Size: 8.000 m along x of the thing, by 0.700")
      hand.turn(hand.pixel(taken + Pga3dVector(-9, 0, 0)), isDown = true, GLFW_KEY_LEFT_CONTROL)
      assert(isNear(hand.handles.stretched(place, size), Pga3dVector(1, 6, 5)))
      hand.turn(hand.pixel(taken + Pga3dVector(-9, 0, 0)), isDown = true)
      assert(isNear(hand.handles.stretched(place, size), Pga3dVector(0.01, 6, 5)))
    }
  }

  test("from the front and without perspective the sides of the picture are pulled and stretched, and the two along the look have no balls") {
    val size = Pga3dVector(8, 6, 8)
    val eye = Pga3dPoint(0, 1, 12)
    for ((axis, isLess, way) <- Seq((0, false, Pga3dVector(1, 0, 0)), (0, true, Pga3dVector(-1, 0, 0)), (1, false, Pga3dVector(0, 1, 0)))) {
      val hand = newHand(Placement.id, size, isAfar = true, eye)
      val taken = sideOf(Placement.id, size, axis, isLess)
      hand.drag(hand.pixel(taken), hand.pixel(taken + way * 0.5))
      assert(hand.handles.handle == pullOf(axis, isLess))
      assert(isNear(sideOf(hand.handles.place, hand.handles.stretched(Placement.id, size), axis, isLess) - taken, way * 0.5, 1e-6))
    }

    val hand = newHand(Placement.id, size, isAfar = true, eye)
    val under = hand.under(hand.pixel(sideOf(Placement.id, size, axis = 2, isLess = false)))
    assert(under != pullOf(2, isLess = false) && under != pullOf(2, isLess = true))

    val middle = hand.pixel(Placement.id.pose.origin)
    hand.move((x = middle.x + 95, y = middle.y))
    hand.press(GLFW_KEY_S, GLFW_KEY_X)
    hand.move((x = middle.x + 195, y = middle.y))
    assert(isNear(hand.handles.stretched(Placement.id, size), Pga3dVector(16, 6, 8)))
  }

  test("the balls of a small thing stand beyond the arrows, rings and squares, and take nothing from them; without a size there are none") {
    val size = Pga3dVector(0.02, 0.02, 0.02)
    val hand = newHand(Placement.id, size)
    val zero = Pga3dPoint(0, 0, 0)
    val axes = Seq(Pga3dVector(1, 0, 0), Pga3dVector(0, 1, 0), Pga3dVector(0, 0, 1))
    for (axis <- 0 until 3) {
      assert(hand.under(hand.pixel(zero + axes(axis) * (1.3 * hand.radius))) == PlaceHandle.at(axis))
      for (sign <- Seq(1, -1)) assert(hand.under(hand.pixel(zero + axes(axis) * (HandleShapes.ballsFrom * sign * hand.radius) + Pga3dVector(0, if (axis == 1) 0 else 0.01, 0))) == pullOf(axis, isLess = sign < 0))
    }
    assert(hand.under(hand.pixel(zero)) == PlaceHandle.Scale)
    hand.size = null
    assert(hand.under(hand.pixel(zero - axes(0) * (HandleShapes.ballsFrom * hand.radius))) == null)
  }
}
