package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.handle.{PlaceHandle, PlaceHandles, PlaceSteps}
import me.kright.prostor.view.{DisplayArea, Displays, Viewpoint}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class PlaceHandlesSuite extends AnyFunSuite {
  private val (width, height) = (1280, 720)
  private val origin = Pga3dPoint(0, 0, 0)

  private def looking(eye: Pga3dPoint, at: Pga3dPoint, fovY: Double = 0.9, corner: Int = 0): Viewpoint =
    Displays.single(fovY, width.toDouble / height).viewpoint(Placement.looking(eye, at).pose, ArraySeq(DisplayArea(corner, corner, width, height)))

  private def turned(thing: Placement): Placement = thing * Placement.at(0, 0, 0, yaw = 0.7, pitch = 0.4, bank = -0.3)

  /** near, far, and near again at a place far from zero; each with perspective and without */
  private val views = ArraySeq[(eye: Pga3dPoint, thing: Pga3dPoint)](
    (eye = Pga3dPoint(2, 2.5, -4), thing = origin),
    (eye = Pga3dPoint(-300, 260, 500), thing = Pga3dPoint(3, 0, 1)),
    (eye = Pga3dPoint(100003, 52, -200004), thing = Pga3dPoint(100000, 50, -200000)))

  private def hands: ArraySeq[TestHand] = for (view <- views; ofThing <- ArraySeq(false, true); isAfar <- ArraySeq(false, true)) yield {
    val near = looking(view.eye, view.thing)
    val hand = new TestHand(if (isAfar) near.fromAfar((view.eye - view.thing).norm) else near, turned(Placement.at(view.thing.x, view.thing.y, view.thing.z)))
    hand.handles.ofThing = ofThing
    hand
  }

  /** of the angle between an axis and the look */
  private def cosine(hand: TestHand, axis: Int): Double = Math.abs((hand.viewpoint.position - hand.thing.pose.origin).normalizedByNorm.antiDotI(hand.axis(axis)))

  /** each axis of each of [[hands]] that is seen from such an angle, which are most of them */
  private def seen(least: Double, most: Double): ArraySeq[(number: Int, hand: TestHand)] = {
    val chosen = for (number <- ArraySeq(0, 1, 2); hand <- hands; cosine = this.cosine(hand, number) if cosine > least && cosine < most) yield (number = number, hand = hand)
    assert(chosen.size >= 12)
    chosen
  }

  private def distance(hand: TestHand): Double = (hand.viewpoint.position - hand.thing.pose.origin).norm

  private def isNear(a: Pga3dVector, b: Pga3dVector, error: Double): Boolean = (a - b).norm < error

  test("an arrow takes the thing along its axis to where the mouse is, near, far, and far from zero") {
    for ((number, hand) <- seen(0, 0.95)) {
      val (start, axis, far) = (hand.thing, hand.axis(number), distance(hand))
      val taken = start.pose.origin + axis * (1.1 * hand.radius)
      hand.drag(hand.pixel(taken), hand.pixel(taken + axis * (0.1 * far)))
      assert(hand.handles.handle == PlaceHandle.at(number))
      assert(isNear(hand.thing.pose.origin - start.pose.origin, axis * (0.1 * far), 1e-7 * far))
      assert(Math.abs(hand.handles.amount - 0.1 * far) < 1e-7 * far)
      assert(isNear(hand.thing.pose.axisZ, start.pose.axisZ, 1e-12) && hand.thing.scale == start.scale)
    }
  }

  test("a square takes it across two axes, and its middle is hit as its edge is") {
    for (share <- ArraySeq(0.435, 0.575); (number, hand) <- seen(0.3, 1)) {
      hand.handles.turns = false
      val (start, a, b, far) = (hand.thing, hand.axis(number + 1), hand.axis(number + 2), distance(hand))
      val (taken, by) = (start.pose.origin + (a + b) * (share * hand.radius), a * (0.07 * far) - b * (0.05 * far))
      hand.drag(hand.pixel(taken), hand.pixel(taken + by))
      assert(hand.handles.handle == PlaceHandle.at(3 + number))
      assert(isNear(hand.thing.pose.origin - start.pose.origin, by, 1e-7 * far))
    }
  }

  test("a ring turns the thing as far as the mouse goes round, over more than one turn too, and leaves it at its place") {
    for ((number, hand) <- seen(0.21, 1)) {
      hand.handles.moves = false
      val (start, axis) = (hand.thing, hand.axis(number))
      val center = start.pose.origin
      val toEye = hand.viewpoint.position - center
      // the nearest point of the ring to the eye, and then round it
      val begin = Math.atan2(toEye.antiDotI(hand.axis(number + 2)), toEye.antiDotI(hand.axis(number + 1))) + 0.3
      val spots = (0 to 50).map(i => hand.pixel(center + hand.onRing(number, begin + 0.15 * i)))
      hand.drag(spots*)
      assert(hand.handles.handle == PlaceHandle.at(6 + number))
      assert(Math.abs(hand.handles.amount - 7.5) < 1e-6)
      val side = Pga3dVector.crossRightHanded(axis, start.pose.axisX)
      val along = axis * axis.antiDotI(start.pose.axisX)
      assert(isNear(hand.thing.pose.axisX, along + (start.pose.axisX - along) * Math.cos(7.5) + side * Math.sin(7.5), 1e-6))
      assert((hand.thing.pose.origin - center).norm < 1e-9 * (1 + (center - origin).norm))
      assert(Math.abs(hand.thing.pose.bulkNorm - 1) < 1e-12)
    }
  }

  test("a ring seen from its edge turns by the mouse that goes along it, a radius for a radian") {
    val hand = new TestHand(looking(Pga3dPoint(0, 0.2, -6), origin), Placement.id)
    val front = hand.pixel(Pga3dPoint(-0.5 * hand.radius, 0, -Math.sqrt(0.75) * hand.radius))
    val aside = hand.pixel(Pga3dPoint(-hand.radius, 0, 0)).x - hand.pixel(origin).x
    hand.drag(front, (x = front.x + 2 * aside, y = front.y))
    assert(hand.handles.handle == PlaceHandle.TurnY)
    assert(Math.abs(hand.handles.amount - 2) < 0.01, "what is nearest to the viewer goes with the mouse")
    assert(isNear(-hand.thing.pose.axisZ, Pga3dVector(-Math.sin(2), 0, -Math.cos(2)), 0.01))
  }

  test("the cube doubles the size for each radius to the right or up, halves it the other way, and it never comes to nothing") {
    val hand = new TestHand(looking(Pga3dPoint(2, 2, -4), origin), Placement.at(0, 0, 0, scale = 3))
    val radius = hand.handles.size / 2 * height
    val middle = hand.pixel(origin)
    hand.drag(middle, (x = middle.x + radius, y = middle.y))
    assert(hand.handles.handle == PlaceHandle.Scale && Math.abs(hand.thing.scale - 6) < 1e-9 && Math.abs(hand.handles.amount - 2) < 1e-9)
    hand.turn((x = middle.x, y = middle.y + 2 * radius), isDown = true)
    assert(Math.abs(hand.thing.scale - 0.75) < 1e-9)
    hand.turn((x = -5000, y = 5000), isDown = true, GLFW_KEY_LEFT_CONTROL)
    assert(Math.abs(hand.thing.scale - 0.3) < 1e-9)
  }

  test("Ctrl goes by steps from where the drag began, and back without them when it is up") {
    val hand = new TestHand(looking(Pga3dPoint(2, 2.5, -4), origin), Placement.at(0.1, 0, 0), new PlaceHandles(PlaceSteps(metres = 0.5, turn = 0.25)))
    val taken = hand.thing.pose.origin + Pga3dVector(1.1 * hand.radius, 0, 0)
    val end = hand.pixel(taken + Pga3dVector(0.8, 0, 0))
    hand.drag(hand.pixel(taken))
    hand.turn(end, isDown = true, GLFW_KEY_LEFT_CONTROL)
    assert(Math.abs(hand.thing.pose.origin.x - 1.1) < 1e-9)
    hand.turn(end, isDown = true)
    assert(Math.abs(hand.thing.pose.origin.x - 0.9) < 1e-6)
    hand.letGo()

    val ring = Math.PI + 0.7
    hand.drag(hand.pixel(hand.thing.pose.origin + hand.onRing(1, ring)))
    hand.turn(hand.pixel(hand.thing.pose.origin + hand.onRing(1, ring + 0.7)), isDown = true, GLFW_KEY_LEFT_CONTROL)
    assert(hand.handles.handle == PlaceHandle.TurnY && Math.abs(hand.handles.amount - 0.75) < 1e-9)
  }

  test("nothing adds up: wherever the mouse was between, the place is that of its last pixel, to the bit") {
    val random = new Random(7)
    for (number <- 0 until 6; hand <- hands) {
      val axes = if (number < 3) hand.axis(number) * 1.1 else (hand.axis(number + 1) + hand.axis(number + 2)) * 0.55
      val taken = hand.pixel(hand.thing.pose.origin + axes * hand.radius)
      val end = (x = taken.x + 40, y = taken.y - 30)
      val other = new TestHand(hand.viewpoint, hand.thing)
      other.handles.ofThing = hand.handles.ofThing
      for (one <- ArraySeq(hand, other)) one.handles.turns = false
      hand.drag(taken, end)
      other.drag((taken +: Seq.fill(50)((x = random.between(0.0, 1280.0), y = random.between(0.0, 720.0))) :+ end)*)
      assert(hand.thing == other.thing)
    }
  }

  test("the camera may fly meanwhile: what was taken stays under the mouse") {
    val hand = new TestHand(looking(Pga3dPoint(2, 2.5, -4), origin), Placement.id)
    val taken = Pga3dPoint(1.1 * hand.radius, 0, 0)
    val mouse = hand.pixel(taken)
    hand.drag(mouse)
    for (i <- 1 to 20) {
      hand.viewpoint = looking(Pga3dPoint(2 + 0.1 * i, 2.5, -4 - 0.1 * i), origin)
      hand.turn(mouse, isDown = true)
    }
    val shown = hand.pixel(taken + (hand.thing.pose.origin - origin))
    val axis = hand.pixel(taken + (hand.thing.pose.origin - origin) + Pga3dVector(0.01, 0, 0))
    val across = ((mouse.x - shown.x) * (axis.x - shown.x) + (mouse.y - shown.y) * (axis.y - shown.y)) / Math.hypot(axis.x - shown.x, axis.y - shown.y)
    assert(Math.abs(across) < 1e-6 && hand.thing.pose.origin.x != 0 && hand.thing.pose.origin.y == 0)
  }

  test("an arrow that points at the eye, and a square seen from its edge, are not taken") {
    for (number <- 0 until 3; sign <- ArraySeq(1.0, -1.0)) {
      val axis = ArraySeq(Pga3dVector(1, 0, 0.001), Pga3dVector(0.001, 1, 0), Pga3dVector(0, 0.001, 1))(number)
      val hand = new TestHand(looking(origin + axis * (5 * sign), origin), Placement.id)
      hand.handles.scales = false
      val ways = for (i <- 0 until 3) yield hand.axis(i)
      val lit = (for (x <- 440 until 840 by 4; y <- 160 until 560 by 4) yield hand.under((x = x, y = y))).toSet
      assert(!lit.contains(PlaceHandle.at(number)) && !lit.contains(PlaceHandle.at(3 + (number + 1) % 3)) && !lit.contains(PlaceHandle.at(3 + (number + 2) % 3)))
      for (i <- 0 until 3 if i != number) assert(lit.contains(PlaceHandle.at(i)) && ways(i).norm == 1)
      assert(lit.contains(PlaceHandle.at(3 + number)))
      for (i <- 6 until 9) assert(lit.contains(PlaceHandle.at(i)), "a ring is always there")
    }
  }

  test("where the mouse shows no place the thing stays where it was last: over the horizon, beyond the end of an arrow's line") {
    val hand = new TestHand(looking(Pga3dPoint(0, 2, -6), Pga3dPoint(0, 1, 0)), Placement.id)
    val square = (Pga3dVector(0.55, 0, 0.55) * hand.radius)
    hand.drag(hand.pixel(origin + square), hand.pixel(Pga3dPoint(1, 0, 30) + square))
    val last = hand.thing
    assert(hand.handles.handle == PlaceHandle.MoveZX && (last.pose.origin - Pga3dPoint(1, 0, 30)).norm < 1e-6)
    assert(!hand.turn((x = 640, y = 1), isDown = true) && hand.thing == last)
    hand.turn((x = 640, y = 10000), isDown = true)
    assert(hand.thing.pose.origin.z.isFinite)
    hand.letGo()

    val arrow = new TestHand(looking(Pga3dPoint(0.3, 2, -6), Pga3dPoint(0, 1, 0)), Placement.id)
    arrow.drag(arrow.pixel(Pga3dPoint(0, 0, 1.1 * arrow.radius)))
    for (y <- 700 to -2000 by -10) {
      arrow.turn((x = 640, y = y), isDown = true)
      assert(arrow.thing.pose.origin.z.isFinite && arrow.thing.pose.origin.z < 1000 && arrow.thing.pose.origin.z > -6)
    }
  }

  test("Esc gives the place back to the bit, and nothing is taken until the button goes down anew; a click that moves nothing is no step of undo") {
    val hand = new TestHand(looking(Pga3dPoint(2, 2.5, -4), origin), turned(Placement.id))
    val start = hand.thing
    val taken = hand.pixel(start.pose.origin + Pga3dVector(1.1 * hand.radius, 0, 0))
    val end = (x = taken.x - 100, y = taken.y)
    hand.drag(taken, end)
    assert(hand.handles.isHeld && hand.thing != start && hand.handles.before == start)
    assert(hand.turn(end, isDown = true, GLFW_KEY_ESCAPE) && hand.thing == start && !hand.handles.isHeld && !hand.handles.isDone)
    assert(!hand.turn(taken, isDown = true) && !hand.handles.isHeld && hand.handles.handle == null)

    hand.drag(taken)
    assert(hand.handles.isHeld)
    hand.letGo()
    assert(!hand.handles.isHeld && !hand.handles.isDone && hand.thing == start)

    hand.drag(taken, end)
    val moved = hand.thing
    hand.letGo()
    assert(hand.handles.isDone && hand.thing == moved && hand.handles.before == start)
    hand.letGo()
    assert(!hand.handles.isDone)
  }

  test("what is under the mouse is lit before the click, and only there; not while the mouse turns the camera, is over a panel's drag, or outside") {
    val hand = new TestHand(looking(Pga3dPoint(2, 2.5, -4), origin), Placement.id)
    val tip = hand.pixel(Pga3dPoint(0, 1.25 * hand.radius, 0))
    assert(hand.under(tip) == PlaceHandle.MoveY && hand.under(hand.pixel(origin)) == PlaceHandle.Scale && hand.under((x = 20, y = 20)) == null)
    hand.input.capturesMouse = true
    assert(hand.under(tip) == null)
    hand.input.capturesMouse = false
    hand.input.isMouseInside = false
    assert(hand.under(tip) == null)
    hand.input.isMouseInside = true
    hand.turn((x = 20, y = 20), isDown = true)
    hand.turn(tip, isDown = true)
    assert(hand.handles.handle == null && !hand.handles.isHeld)

    hand.handles.moves = false
    assert(hand.under(tip) == null)
    hand.handles.moves = true
    hand.viewpoint = looking(Pga3dPoint(0, 0, 5), Pga3dPoint(0, 0, 10))
    assert(hand.under((x = 640, y = 360)) == null, "behind the eye")
  }

  test("they are as large in the picture at any distance, and with any angle of view") {
    val sizes = for (far <- ArraySeq(0.5, 5.0, 5000.0); fovY <- ArraySeq(0.3, 1.2)) yield {
      val hand = new TestHand(looking(Pga3dPoint(0, 0, -far), origin, fovY), Placement.id)
      (360 to 0 by -1).filter(y => hand.under((x = 640, y = y)) == PlaceHandle.MoveY).min
    }
    assert(sizes.max - sizes.min <= 1 && sizes.min > 200 && sizes.max < 240)
  }

  test("a border around what is shown changes nothing: the same pixels take the same handles") {
    val (eye, border) = (Pga3dPoint(2, 2.5, -4), 90)
    val hand = new TestHand(looking(eye, origin), Placement.id)
    val bordered = new TestHand(looking(eye, origin, corner = border).withBorder(border).copy(margin = border), Placement.id)
    val found = for (x <- 500 to 780 by 5; y <- 220 to 500 by 5) yield {
      val taken = hand.under((x = x, y = y))
      assert(bordered.under((x = x, y = y)) == taken, s"at $x, $y")
      taken
    }
    assert(found.distinct.size > 8)
  }

  test("over several displays: taken on one and carried to another, from which side it is seen makes no difference") {
    val displays = Displays.row(3, width = 0.6, height = 0.34, distance = 0.7, turn = 0.6)
    val areas = ArraySeq.tabulate(3)(i => DisplayArea(i * width, 0, width, height))
    val viewpoint = displays.viewpoint(Placement.looking(Pga3dPoint(0, 1, -8), Pga3dPoint(0, 1, 0)).pose, areas)
    val hand = new TestHand(viewpoint, Placement.id)
    val taken = Pga3dPoint(1.1 * hand.radius, 0, 0)
    assert(viewpoint.onDisplay(taken).nn.display == 1 && viewpoint.onDisplay(Pga3dPoint(7, 0, 0)).nn.display == 0)
    hand.drag(hand.pixel(taken), hand.pixel(taken + Pga3dVector(7, 0, 0)))
    assert(isNear(hand.thing.pose.origin - origin, Pga3dVector(7, 0, 0), 1e-6))
    hand.letGo()
    assert(hand.under(hand.pixel(hand.thing.pose.origin)) == PlaceHandle.Scale)
  }
}
