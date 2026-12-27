package me.kright.prostor.editor

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.engine.handle.{HandleCone, PlaceHandle, PlaceHandles, PlaceMotion}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.scenefile.{Layout, LayoutLamp, LayoutThing}
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.SceneNode
import org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT

import scala.collection.immutable.ArraySeq

/** Moves, turns, scales and stretches all that is chosen, together: by [[PlaceHandles]] and by what G, R and S begin; opens the cone of a lamp. Each time is one step of undo. */
private[editor] final class ThingHands(app: ProstorApp, scene: EditedScene, chosen: ChosenThings) {
  private val handles = new PlaceHandles
  private var starts = ArraySeq.empty[(node: SceneNode, thing: LayoutThing, place: Placement)]
  /** what the motion began with, which may have things that are in no step yet */
  private var from = scene.layout
  private var step = ""
  private var hasBegun = false
  /** the motion that goes on is by a handle */
  private var isByHandle = false
  private var motion = PlaceMotion.Move
  /** the motion was chosen in the bar at the top */
  private var isFromBar = false
  private var wasClicked = false
  private var kind = ShownHandles.Move
  shown = kind

  def isHeld: Boolean = handles.isHeld

  /** `D: 2.000 m along x` and how it is ended, empty while nothing is held */
  def text: String = if (!isHeld || isByHandle) handles.text else {
    val isCopy = !(from eq scene.layout)
    s"${handles.text}      a click keeps it, the right button ${if (isCopy) "leaves the copy where the first one is" else "gives it back"}"
  }

  /** A handle was pressed and let go where it was, in this turn: a click on what lies under it. */
  def isClicked: Boolean = wasClicked

  /** the button that goes down now takes a handle, and not what lies under it */
  def isUnderMouse: Boolean = starts.nonEmpty && handles.handle != null

  /** the arrows go along the axes of the last chosen thing, not of the world */
  def isAlongThing: Boolean = handles.ofThing

  def isAlongThing_=(isAlong: Boolean): Unit = handles.ofThing = isAlong

  /** which of the handles there are */
  def shown: ShownHandles = kind

  def shown_=(shown: ShownHandles): Unit = {
    kind = shown
    handles.moves = shown == ShownHandles.Move || shown == ShownHandles.All
    handles.turns = shown == ShownHandles.Turn || shown == ShownHandles.All
    showScale()
  }

  /** a lamp has no size, only the way between several grows */
  private def showScale(): Unit = handles.scales = (kind == ShownHandles.Scale || kind == ShownHandles.All) && !(starts.size == 1 && starts(0).thing.lamp != null)

  /** @param from has all that is chosen, and is seen already
   *  @param step its name for undo */
  def begin(motion: PlaceMotion, viewpoint: Viewpoint, from: Layout, step: String): Unit = {
    this.from = from
    this.step = step
    this.motion = motion
    isFromBar = false
    takeStarts()
    handles.begin(motion, middle, viewpoint, app.input)
    hasBegun = true
    isByHandle = false
    wasClicked = false
  }

  /** What was begun in this turn was chosen in the bar, far from the things: the mouse counts as being beside them, and until the end it has no edge of a window before it. */
  def goOnFromBar(viewpoint: Viewpoint): Unit = {
    handles.giveBack()
    val seen = app.onDisplay(viewpoint, middle.pose.origin)
    val (x, y) = if (seen == null) (0.5, 0.5) else (seen.x, seen.y)
    handles.begin(motion, middle, viewpoint, app.input, mouseAt = (x = x * app.width + ThingHands.beside * app.height, y = y * app.height))
    isFromBar = true
  }

  /** once a frame */
  def follow(viewpoint: Viewpoint): Unit = {
    followMotion(viewpoint)
    if (isFromBar && isHeld) app.input.capturesMouse = true
  }

  private def followMotion(viewpoint: Viewpoint): Unit = {
    if (hasBegun) {
      hasBegun = false
      return
    }

    wasClicked = false
    val wasHeld = handles.isHeld
    if (!wasHeld) {
      from = scene.layout
      takeStarts()
    }
    if (starts.nonEmpty) {
      if (handles.follow(middle, viewpoint, app.input, sizeOfOne, coneOfOne)) showCarried()
      if (!wasHeld && handles.isHeld) {
        step = s"$nameOfHeld $chosen"
        isByHandle = true
      }
      if (wasHeld && !handles.isHeld) end()
    }
  }

  /** over the world, if something is chosen */
  def draw(viewpoint: Viewpoint): Unit = if (starts.nonEmpty) handles.draw(app.lines, viewpoint)

  /** The size of a shape is in its line, so it is shown by that: its mesh is made anew. So is a cone that is opened. */
  private def showCarried(): Unit =
    if (starts.exists(_.thing.shape != null) || handles.handle == PlaceHandle.OpenCone) scene.preview(carried) else starts.foreach(start => app.scene.move(start.node, handles.carried(start.place)))

  private def carried: Layout = starts.foldLeft(from)((layout, start) => layout.withThing(carried(start.thing, start.place)))

  private def carried(thing: LayoutThing, place: Placement): LayoutThing = {
    val moved = thing.moved(handles.carried(place))
    val (shape, lamp) = (moved.shape, moved.lamp)
    if (shape != null) moved.copy(shape = shape.resized(handles.stretched(place, shape.size)))
    else if (lamp != null) opened(moved, lamp)
    else moved
  }

  private def opened(thing: LayoutThing, lamp: LayoutLamp): LayoutThing = {
    val before = lamp.outer
    if (before == null) thing
    else {
      val now = handles.opened(before)
      if (now == before) thing else thing.copy(lamp = lamp.opened(now))
    }
  }

  private def end(): Unit = {
    wasClicked = isByHandle && !handles.isDone && !app.input.mouseButtons.isDown(GLFW_MOUSE_BUTTON_LEFT)
    isByHandle = false
    val next = if (handles.isDone) carried else from
    if (!(next eq scene.layout)) scene.put(next, step) else if (!(scene.standing.layout eq next)) scene.preview(next)
    // to the rounded numbers of the file, also where they are what they were
    starts.foreach(start => app.scene.move(start.node, next.thing(start.thing.name).place))
  }

  private def takeStarts(): Unit = {
    starts = chosen.names.map { name =>
      val thing = from.thing(name)
      (node = scene.standing.node(name), thing = thing, place = thing.place)
    }
    handles.stretches = starts.exists(_.thing.shape != null)
    showScale()
  }

  /** null without balls on its sides */
  private def sizeOfOne: Pga3dVector | Null = {
    val shape = if (starts.size == 1 && kind != ShownHandles.Turn && kind != ShownHandles.None) starts(0).thing.shape else null
    if (shape == null) null else shape.size
  }

  /** null without a ball on its edge */
  private def coneOfOne: HandleCone | Null = {
    val lamp = if (starts.size == 1 && kind != ShownHandles.None) starts(0).thing.lamp else null
    val outer = if (lamp == null) null else lamp.outer
    if (outer == null) null else HandleCone(outer, LampMarks.edgeOf(scene.standing.lamp(starts(0).thing.name).nn))
  }

  private def middle: Placement = PlaceHandles.middle(FlatArray.from(starts.map(_.place)))

  private def nameOfHeld: String = {
    val held = handles.handle
    if (held == null || held.isArrow || held.isSquare) "move" else if (held.isRing) "turn" else if (held.isPull) "size" else if (held == PlaceHandle.OpenCone) "open" else "scale"
  }
}


private object ThingHands {
  /** of the height of the picture: for S and R the mouse is to the right of the middle */
  private inline val beside = 0.2
}


/** Of the handles of what is chosen. All at once are over a small thing, and no click comes to it. */
private[editor] enum ShownHandles(val title: String) derives CanEqual {
  case Move extends ShownHandles("arrows, to move")
  case Turn extends ShownHandles("rings, to turn")
  case Scale extends ShownHandles("a cube, to scale")
  case All extends ShownHandles("all of them")
  case None extends ShownHandles("none, as in Blender by default")
}
