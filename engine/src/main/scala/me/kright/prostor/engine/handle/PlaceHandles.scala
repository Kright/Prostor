package me.kright.prostor.engine.handle

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.engine.{ButtonTaken, FineMouse, FrameInput, given}
import me.kright.prostor.view.{Lines, Viewpoint}
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*

/** Arrows, squares, rings, a cube, and balls on the sides of what has a size, by which the left button of the mouse moves, turns, scales and stretches a thing. As large in the picture at any distance, and never behind
 * anything. They know nothing of the thing but its place, and change nothing by themselves. Ctrl goes by [[steps]], Shift a tenth of the way, Esc gives the place back.
 *
 * With [[byKeys]] the same without a button, as in Blender. */
final class PlaceHandles(var steps: PlaceSteps = PlaceSteps()) {
  /** which of them there are: arrows with squares, rings, the cube */
  var moves, turns, scales = true
  /** along the axes of the thing and not of the world */
  var ofThing = false
  /** With [[byKeys]] X, Y and Z are of S too: what is dragged has sizes along its axes, and the program takes them by [[stretched]]. */
  var stretches = false
  /** a ring is so large, a share of the height of the display */
  var size = 0.28
  /** G moves the thing with the mouse, in the plane of the picture, R turns it around the look, S scales it. Then X, Y or Z: along that axis, pressed again along that of the thing, once more
   * along none; with Shift, along the two others. Digits, `.`, `-` and Backspace: so much, metres, degrees or times. G, R and S go over to one another. A click, Enter or Space
   * keeps the place, the right button or Esc gives it back. */
  var byKeys = false

  private val shapes = new HandleShapes
  private val view = new HandleView
  private val mouse = new FineMouse
  private val left = new ButtonTaken(GLFW_MOUSE_BUTTON_LEFT)
  private val right = new ButtonTaken(GLFW_MOUSE_BUTTON_RIGHT)
  private val current = FlatArray[Placement](1)
  private var drag: HandleDrag | Null = null
  /** that one or the last, null if it was given back */
  private var latest: HandleDrag | Null = null
  /** of the box that stands on the place, for its sides */
  private var box: Pga3dVector | Null = null
  /** of what shines, for its edge */
  private var cone: HandleCone | Null = null
  /** null while a button holds it */
  private var keys: PlaceKeys | Null = null
  private var under: PlaceHandle | Null = null
  private var hasMoved = false
  private var old = Placement.id
  current(0) = old

  /** where the thing is to be, by the last [[follow]] */
  def place: Placement = current(0)

  /** where it was before the drag that goes on, or the last one */
  def before: Placement = old

  /** Where another thing is to be that is dragged together with this one and stood at `from` [[before]]: for several that are chosen, with `place` of [[follow]] a [[PlaceHandles.middle]]. */
  def carried(from: Placement): Placement = {
    val (now, last) = (current(0), latest)
    if (last != null && last.isStretched && last.handle.isStretch) Placement(Pga3dTranslator.addVector((old.pose.origin + last.stretched(from.pose.origin - old.pose.origin)).toVectorUnsafe).geometric(from.pose.bulk), from.scale)
    else if (now.isSame(old)) from
    else {
      val turn = now.pose.bulk.geometric(old.pose.bulk.reverse)
      val origin = now.pose.origin + turn.sandwich(from.pose.origin - old.pose.origin) * (now.scale / old.scale)
      Placement(Pga3dTranslator.addVector(origin.toVectorUnsafe).geometric(turn.geometric(from.pose.bulk).normalizedByNorm), from.scale * now.scale / old.scale)
    }
  }

  /** The size that a thing is to have which was `size` and stood at `from` [[before]], along its own axes: by a side that is pulled, and by S with an axis. What the cube and S alone do is in
   * the scale of [[place]] and [[carried]]. */
  def stretched(from: Placement, size: Pga3dVector): Pga3dVector = {
    val last = latest
    if (last == null) size else last.stretched(from, size)
  }

  /** The angle, radians from its axis, that a cone is to have which had `angle` [[before]]: by the ball at its edge. */
  def opened(angle: Double): Double = {
    val last = latest
    if (last == null) angle else last.opened(angle)
  }

  def isHeld: Boolean = drag != null

  /** One was let go in this turn, and [[place]] or the size is another than [[before]]: a step of undo. */
  def isDone: Boolean = hasMoved

  /** the one that is held, or the one under the mouse, which a click would take; null while a key moves the thing */
  def handle: PlaceHandle | Null = under

  /** How far the one that is held has gone, 0 if none is: metres; radians, against the clock for who looks at the arrow's tip; for the cube and S, how many times larger. */
  def amount: Double = {
    val held = drag
    if (held == null) 0 else held.amount
  }

  /** What is held and how far it has gone, for a line on the screen: `D: 2.000 m along x`, with what is typed as `D: [2] m along x`. Empty if nothing is. */
  def text: String = {
    val (held, typing) = (drag, keys)
    if (held == null) "" else PlaceText.of(held, current(0).pose.origin - old.pose.origin, if (typing == null) null else typing.typed)
  }

  /** Once a turn, before the program answers a click: while [[handle]] is not null the click was for that, and not for what lies under it. A click that ends a drag by keys is not in `input`
   * any more. The program's own keys are asked for before it, and only if not [[isHeld]].
   *
   * @param place     of the thing now, in the world; while one is held it is not looked at
   * @param viewpoint of `app.look`, or of another view with its own `input`
   * @param size      of a box that stands on `place` by the middle of its bottom: then each side has a ball that pulls it, and the opposite one stays. Of `place` and [[stretched]] is what comes of it
   * @param cone      of a lamp that is at `place`: then a ball at its edge opens it, and [[opened]] is what comes of it
   * @return whether [[place]] is another than after the last turn, or the size, or the cone */
  def follow(place: Placement, viewpoint: Viewpoint, input: FrameInput, size: Pga3dVector | Null = null, cone: HandleCone | Null = null): Boolean = {
    hasMoved = false
    left.read(input)
    right.read(input)
    view.lookThrough(viewpoint, input.x, input.y)
    val (held, typing) = (drag, keys)
    val isOther =
      if (held == null) {
        current(0) = place
        box = size
        this.cone = cone
        begin(viewpoint, input)
        false
      } else {
        mouse.follow(input)
        if (typing == null) followButton(held, input) else followKeys(typing, input)
      }
    input.areKeysTaken = keys != null || left.isDown || right.isDown
    isOther
  }

  /** What G, R and S do, for a program that has another reason, a copy that is moved at once or a line of a menu, and without [[byKeys]] too. In place of [[follow]] in this turn, and only if not [[isHeld]].
   * It ends as after a key: then [[isHeld]] is false, and [[isDone]] tells whether the place is another.
   *
   * @param mouseAt where the mouse counts as being, for one that is far away on a line of a menu: beside the thing; null for where it is */
  def begin(motion: PlaceMotion, place: Placement, viewpoint: Viewpoint, input: FrameInput, mouseAt: (x: Double, y: Double) | Null = null): Unit = {
    require(!isHeld, s"$motion is to begin while something is held")
    hasMoved = false
    current(0) = place
    if (mouseAt == null) mouse.begin(input) else mouse.begin(input, mouseAt.x, mouseAt.y)
    view.lookThrough(viewpoint, mouse.x, mouse.y)
    beginKeys(motion)
    input.areKeysTaken = true
  }

  /** What Esc does, for a program that has another reason: [[place]] is what it was before the drag. Nothing if none is held.
   *
   * @return whether it was another */
  def giveBack(): Boolean = {
    val held = drag
    val isOther = held != null && (held.isStretched || !current(0).isSame(old))
    if (isOther) current(0) = old
    drag = null
    latest = null
    keys = null
    under = null
    isOther
  }

  /** over the world and all lines added before, on every display */
  def draw(lines: Lines, viewpoint: Viewpoint): Unit = {
    val held = drag
    if (begin(viewpoint)) {
      if (held == null) addAll() else shapes.addHeld(held)
      shapes.draw(lines)
    }
  }

  private def addAll(): Unit = {
    val (size, light) = (box, cone)
    if (size != null || light != null) writeOwn()
    if (size != null) shapes.addSides(size)
    if (light != null) shapes.addCone(light)
    shapes.addAll(moves, turns, scales)
  }

  /** of its own, or HotSpot makes objects of the place */
  private def writeOwn(): Unit = HandleAxes.OfThing.write(shapes.own, current(0), view)

  private def begin(viewpoint: Viewpoint, input: FrameInput): Unit = {
    under = if (isFree(input)) nearest(viewpoint, input) else null
    val motion = if (byKeys && !input.capturesMouse && !PlaceHandles.isChord(input)) PlaceMotion.pressed(input) else null
    if (under != null && input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT)) {
      old = current(0)
      mouse.begin(input)
      val taken = under.nn
      val isOpening = taken == PlaceHandle.OpenCone
      hold(new HandleDrag(taken, old, if (ofThing || taken.isPull || isOpening) HandleAxes.OfThing else HandleAxes.OfWorld, shapes.radiusInPixels, view, input.x, input.y,
        size = box, anchor = if (taken.isPull || isOpening) shapes.ballOf(taken) else old.pose.origin,
        cone = if (isOpening) cone else null, across = if (isOpening) shapes.sideOfCone else Pga3dVector.zero))
    } else if (motion != null) {
      mouse.begin(input)
      beginKeys(motion)
    }
  }

  private def hold(next: HandleDrag): Unit = {
    drag = next
    latest = next
  }

  private def beginKeys(motion: PlaceMotion): Unit = {
    old = current(0)
    val typing = new PlaceKeys(old, ofThing, stretches, view, mouse, motion)
    keys = typing
    hold(typing.drag)
    under = null
  }

  private def followButton(held: HandleDrag, input: FrameInput): Boolean = {
    if (input.wasPressed(GLFW_KEY_ESCAPE)) giveBack()
    else if (input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT)) {
      val isOther = held.follow(view, mouse.x, mouse.y, stepsNow(input))
      if (isOther) held.write(current)
      isOther
    } else {
      end()
      false
    }
  }

  private def followKeys(typing: PlaceKeys, input: FrameInput): Boolean = {
    if (input.wasPressed(GLFW_KEY_ESCAPE) || input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_RIGHT)) {
      right.take(input)
      return giveBack()
    }

    typing.read(input)
    val held = typing.drag
    val before = drag.nn
    val isAnew = held ne before
    hold(held)
    var isOther = typing.follow(stepsNow(input))
    if (isAnew) isOther = writeAnew(held) || before.isStretched || held.isStretched
    else if (isOther) held.write(current)
    if (PlaceHandles.isKept(input)) {
      left.take(input)
      end()
    }
    isOther
  }

  /** Of its own, and for another drag alone: two places compared are objects, 208 bytes. */
  private def writeAnew(held: HandleDrag): Boolean = {
    val last = current(0)
    held.write(current)
    !current(0).isSame(last)
  }

  private def end(): Unit = {
    val held = drag
    hasMoved = !current(0).isSame(old) || (held != null && held.isStretched)
    drag = null
    keys = null
  }

  /** null for none */
  private def stepsNow(input: FrameInput): PlaceSteps | Null =
    if (!input.isCtrlDown) null else if (input.isShiftDown) steps.finer else steps

  private def isFree(input: FrameInput): Boolean =
    input.isMouseInside && !input.capturesMouse && (!input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT) || input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT))

  private def nearest(viewpoint: Viewpoint, input: FrameInput): PlaceHandle | Null = {
    if (!begin(viewpoint)) null
    else {
      addAll()
      shapes.nearest(view, input.x, input.y, PlaceHandles.reach)
    }
  }

  private def begin(viewpoint: Viewpoint): Boolean = {
    val held = drag
    if (held != null) {
      shapes.axes := held.axes
      held.writeOrigin(shapes.middle)
    } else {
      (if (ofThing) HandleAxes.OfThing else HandleAxes.OfWorld).write(shapes.axes, current(0), view)
      shapes.middle(0) = current(0).pose.origin
    }
    shapes.begin(viewpoint, size, if (held != null) held.handle else under)
  }
}


object PlaceHandles {
  /** how far beside one it is still taken, a share of the radius of a ring: 8 pixels on a display of 720 */
  private inline val reach = 0.08

  /** What stands for several things together, for [[PlaceHandles.follow]]: the mean of their places, turned as the last of them, of size 1. */
  def middle(places: FlatArray[Placement]): Placement = {
    require(places.size > 0, "the middle of no things")
    val zero = Pga3dPoint(0, 0, 0)
    var sum = Pga3dVector.zero
    var i = 0
    while (i < places.size) {
      sum += places(i).pose.origin - zero
      i += 1
    }
    Placement(Pga3dTranslator.addVector(sum / places.size).geometric(places(places.size - 1).pose.bulk))
  }

  private def isKept(input: FrameInput): Boolean =
    input.mouseButtons.wasPressed(GLFW_MOUSE_BUTTON_LEFT) || input.wasPressed(GLFW_KEY_ENTER) || input.wasPressed(GLFW_KEY_KP_ENTER) || input.wasPressed(GLFW_KEY_SPACE)

  /** Ctrl+S saves, Alt+G is another key of a program */
  private def isChord(input: FrameInput): Boolean = input.isShiftDown || input.isCtrlDown || input.isAltDown
}
