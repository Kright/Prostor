package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.handle.{HandleCone, HandleShapes, PlaceHandle, PlaceHandles}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq

/** Moves a thing by its handles, as a program does with the mouse and the keys of its user. */
final class TestHand(var viewpoint: Viewpoint, var thing: Placement, val handles: PlaceHandles = new PlaceHandles) {
  val input = new FrameInput
  var isRightDown = false
  /** of a thing that has one */
  var size: Pga3dVector | Null = null
  /** of one that shines */
  var cone: HandleCone | Null = null

  /** a turn of the loop with the mouse there
   *
   * @return whether the thing has moved */
  def turn(at: (x: Double, y: Double), isDown: Boolean, keys: Int*): Boolean = {
    input.begin()
    input.x = at.x
    input.y = at.y
    input.mouseButtons.set(GLFW_MOUSE_BUTTON_LEFT, isDown)
    input.mouseButtons.set(GLFW_MOUSE_BUTTON_RIGHT, isRightDown)
    for (key <- 0 until input.keys.count) input.keys.set(key, keys.contains(key))
    val hasMoved = handles.follow(thing, viewpoint, input, size, cone)
    if (hasMoved) thing = handles.place
    hasMoved
  }

  /** what is lit there */
  def under(at: (x: Double, y: Double)): PlaceHandle | Null = {
    turn(at, isDown = false)
    handles.handle
  }

  /** the button goes down at the first pixel and stays down to the last */
  def drag(pixels: (x: Double, y: Double)*): Unit = {
    turn(pixels.head, isDown = false)
    pixels.foreach(turn(_, isDown = true))
  }

  /** each is pressed and let go, one after another; the mouse stays */
  def press(keys: Int*): Unit = keys.foreach(key => pressWith()(key))

  def pressWith(held: Int*)(key: Int): Unit = {
    turn(mouse, isDown = false, held :+ key *)
    turn(mouse, isDown = false, held *)
  }

  def move(to: (x: Double, y: Double), held: Int*): Boolean = turn(to, isDown = false, held *)

  def mouse: (x: Double, y: Double) = (x = input.x, y = input.y)

  def letGo(): Unit = turn((x = input.x, y = input.y), isDown = false)

  /** of the display that shows it */
  def pixel(point: Pga3dPoint): (x: Double, y: Double) = {
    val place = viewpoint.onDisplay(point).nn
    val group = viewpoint.groups(place.display)
    (x = group.x + place.x * group.width - viewpoint.margin, y = group.y + place.y * group.height - viewpoint.margin)
  }

  /** the radius of a ring in metres, for a thing on the first display */
  def radius: Double = {
    val camera = viewpoint.groups(0).cameras(0)
    handles.size / 2 * camera.window.height * (thing.pose.origin - camera.eye).antiDotI(camera.axisForward)
  }

  def axis(number: Int): Pga3dVector = {
    val pose = if (handles.ofThing) thing.pose else Placement.id.pose
    ArraySeq(pose.axisX, pose.axisY, pose.axisZ)(number % 3)
  }

  /** where the ball at the edge of [[cone]] is, where that is longer than the arrows and does not point to the right */
  def ballOfCone: Pga3dPoint = {
    val (light, ahead) = (cone.nn, thing.pose.axisZ)
    val right = viewpoint.groups(0).cameras(0).axisRight
    val across = (right - ahead * ahead.antiDotI(right)).normalizedByNorm
    val far = Math.max(light.length, HandleShapes.ballsFrom * radius)
    thing.pose.origin + ahead * (Math.cos(light.angle) * far) + across * (Math.sin(light.angle) * far)
  }

  /** on the ring around an axis */
  def onRing(number: Int, angle: Double): Pga3dVector = (axis(number + 1) * Math.cos(angle) + axis(number + 2) * Math.sin(angle)) * radius
}
