package me.kright.prostor.engine

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.handle.{HandleCone, PlaceHandle}
import me.kright.prostor.model.Placement
import me.kright.prostor.view.{DisplayArea, Displays}
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** the ball at the edge of a cone of light */
class PlaceConeSuite extends AnyFunSuite {
  private val down = Placement.at(0.5, 3, 0, yaw = 0.3, pitch = -Math.PI / 2)
  private val aside = Placement.at(0, 1, 0, yaw = 0.9, pitch = 0.4)

  private def newHand(lamp: Placement, angle: Double, eye: Pga3dPoint = Pga3dPoint(4, 5, -9), isAfar: Boolean = false): TestHand = {
    val near = Displays.single(0.9, 16.0 / 9).viewpoint(Placement.looking(eye, lamp.pose.origin).pose, ArraySeq(DisplayArea(0, 0, 1280, 720)))
    val hand = new TestHand(if (isAfar) near.fromAfar((eye - lamp.pose.origin).norm) else near, lamp)
    hand.cone = HandleCone(angle, length = 3)
    hand
  }

  /** drags the ball to where it would be of a cone of another angle */
  private def open(hand: TestHand, to: Double, keys: Int*): Unit = {
    val before = hand.cone.nn
    hand.drag(hand.pixel(hand.ballOfCone))
    hand.cone = before.copy(angle = to)
    val there = hand.pixel(hand.ballOfCone)
    hand.cone = before
    hand.turn(there, isDown = true, keys *)
  }

  test("the ball goes with the mouse wherever the lamp shines and the eye is: from aside, from above, from below, without perspective too; the place stays, and it ends as a step of undo") {
    for {
      isAfar <- Seq(false, true)
      (lamp, eye) <- Seq((down, Pga3dPoint(4, 5, -9)), (aside, Pga3dPoint(4, 5, -9)), (down, Pga3dPoint(0.5, 12, -0.001)), (down, Pga3dPoint(0.6, -6, -0.1)), (down, Pga3dPoint(3, 14, -4)))
      (from, to) <- Seq((0.7, 1.2), (0.7, 0.2), (0.2, 0.9), (1.2, 0.7))
      hand = newHand(lamp, from, eye, isAfar)
    } {
      open(hand, to)
      assert(hand.handles.handle == PlaceHandle.OpenCone && hand.handles.isHeld)
      assert(Math.abs(hand.handles.opened(from) - to) < 1e-3, s"$eye $from to $to")
      assert(hand.thing == lamp && hand.handles.carried(aside) == aside)
      hand.letGo()
      assert(hand.handles.isDone && !hand.handles.isHeld && Math.abs(hand.handles.opened(from) - to) < 1e-3)
    }
  }

  test("a cone opens to all around and no farther, closes to half a degree and no more, and one that is narrower than that stays") {
    for ((from, way) <- Seq((3.0, 0.3), (0.05, -0.3))) {
      val hand = newHand(down, from)
      val middle = hand.pixel(down.pose.origin)
      val ball = hand.pixel(hand.ballOfCone)
      val (x, y) = (ball.x - middle.x, ball.y - middle.y)
      hand.drag(ball)
      // round the lamp in the picture
      for (step <- 1 to 5) {
        val turn = -way * step / 5
        hand.turn((x = middle.x + x * Math.cos(turn) - y * Math.sin(turn), y = middle.y + x * Math.sin(turn) + y * Math.cos(turn)), isDown = true)
      }
      val now = hand.handles.opened(from)
      assert(if (way > 0) now == Math.PI else Math.abs(now - Math.PI / 360) < 1e-12, s"$from $now ${hand.handles.text}")
    }
    val narrow = newHand(down, angle = 0.001)
    open(narrow, 0.0001)
    assert(narrow.handles.opened(0.001) >= 0.001 - 1e-12)
  }

  test("Ctrl goes by 5 degrees from edge to edge, the text says the angle, and Esc gives it back") {
    val hand = newHand(down, 0.7)
    open(hand, 1.0, GLFW_KEY_LEFT_CONTROL)
    assert(Math.abs(hand.handles.opened(0.7) - Math.toRadians(57.5)) < 1e-12 && hand.handles.text == "Cone: 115.0° from edge to edge, by 34.8°")
    assert(hand.turn(hand.mouse, isDown = true, GLFW_KEY_ESCAPE) && !hand.handles.isHeld && hand.handles.opened(0.7) == 0.7 && !hand.handles.isDone)
  }

  test("from afar the ball is beyond the arrows, a cone that points to the right has it too, and without a cone there is none") {
    val far = newHand(down, 0.7, eye = Pga3dPoint(40, 50, -90))
    assert(far.radius * 1.5 > 3 && far.under(far.pixel(far.ballOfCone)) == PlaceHandle.OpenCone)
    far.cone = null
    assert(far.under(far.pixel(far.thing.pose.origin)) == PlaceHandle.Scale)
    val right = newHand(Placement.at(0, 1, 0), 0.7)
    right.thing = Placement.looking(Pga3dPoint(0, 1, 0), Pga3dPoint(0, 1, 0) + right.viewpoint.groups(0).cameras(0).axisRight)
    val seen = for (x <- 640 until 1280 by 4; y <- 0 until 720 by 4 if right.under((x = x, y = y)) == PlaceHandle.OpenCone) yield y
    assert(seen.nonEmpty && seen.max < 360)
  }
}
