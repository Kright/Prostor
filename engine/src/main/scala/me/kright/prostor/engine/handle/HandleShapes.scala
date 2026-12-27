package me.kright.prostor.engine.handle

import me.kright.gametools.flatarray.{FlatArray, FlatBuffer}
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{LineColor, Lines, Viewpoint}

/** The [[PlaceHandles]] as lines, by which they are drawn and hit alike. Lengths and widths are shares of the radius of a ring. */
private[engine] final class HandleShapes {
  private val lines = FlatBuffer[HandleLine](512)
  /** whether each can be taken */
  private val isOpen = new Array[Boolean](PlaceHandle.count + 1)
  /** through the display that shows the middle of them */
  private val view = new HandleView
  /** One place, where all of them begin. It and the axes are written before [[begin]]. */
  val middle: FlatArray[Pga3dPoint] = FlatArray[Pga3dPoint](1)
  /** three unit vectors at right angles */
  val axes: FlatArray[Pga3dVector] = FlatArray[Pga3dVector](3)
  /** the same of the thing itself, for its sides and its cone; written before [[addSides]] and [[addCone]] */
  val own: FlatArray[Pga3dVector] = FlatArray[Pga3dVector](3)
  /** where the balls are, in the order of the handles, from the last [[addSides]] and [[addCone]] on */
  private val balls = FlatArray[Pga3dPoint](7)
  /** the ball of a cone is on this side of its axis: one unit vector */
  private val asideOfCone = FlatArray[Pga3dVector](1)
  /** of a ring */
  private var metres, pixels = 0.0
  /** drawn in another colour */
  private var lit: PlaceHandle | Null = null

  def radiusInPixels: Double = pixels

  /** Takes away all lines. False if the middle is behind the eye: then there is nothing to add.
   *
   * @param size of a ring, a share of the height of the display */
  def begin(viewpoint: Viewpoint, size: Double, lit: PlaceHandle | Null): Boolean = {
    lines.clear()
    java.util.Arrays.fill(isOpen, false)
    this.lit = lit
    val isSeen = view.lookAt(viewpoint, middle)
    if (isSeen) {
      pixels = 0.5 * size * view.height
      metres = pixels * view.pixel * view.ahead(middle(0) - view.eye)
    }
    isSeen
  }

  /** all that can be taken, what is farther from the eye first */
  def addAll(moves: Boolean, turns: Boolean, scales: Boolean): Unit = {
    if (moves) addArrows(areNear = false)
    if (turns) for (i <- FastRange(3)) addRing(i, isWhole = false)
    if (moves) for (i <- FastRange(3)) addSquare(i, isHeld = false)
    if (scales) addCube()
    if (moves) addArrows(areNear = true)
  }

  /** A ball for each side of a box that stands on the middle: on the side, or beyond the arrows if the side is nearer, with a line to it. */
  def addSides(size: Pga3dVector): Unit = {
    val toEye = (view.eye - middle(0)).normalizedByNorm
    for (i <- FastRange(6)) {
      val axis = i % 3
      addSide(i, HandleDrag.along(size, axis), if (axis == 1) 0 else size.y / 2, own(axis).antiDotI(toEye))
    }
  }

  /** @param length of the box along the axis of the side
   *  @param height of the ball over the middle of the bottom
   *  @param cos    of the angle between the axis and the look */
  private def addSide(number: Int, length: Double, height: Double, cos: Double): Unit = {
    val (axis, isLess) = (number % 3, number >= 3)
    val side = if (axis != 1) length / 2 else if (isLess) 0 else length
    val sign = if (isLess) -1.0 else 1.0
    val far = Math.max(side, HandleShapes.ballsFrom * metres)
    balls(number) = middle(0) + (own(1) * height + own(axis) * (far * sign))

    val handle = PlaceHandle.PullX.ordinal + number
    val opacity = open(PlaceHandle.at(handle), Math.sqrt(Math.max(0.0, 1 - cos * cos)), isHeld = false)
    val back = (side - far) * sign
    addAt(HandleShapes.nobody, number, own(axis).x * back, own(axis).y * back, own(axis).z * back, HandleShapes.trackWidth, opacity * HandleShapes.trackOpacity, axis)
    addAt(handle, number, 0, 0, 0, HandleShapes.ballWidth, opacity, paintOf(PlaceHandle.at(handle), axis))
  }

  /** A ball on the edge of a cone along the own z, where it is seen the farthest to the right: at the end of the edge or beyond the arrows, with a line to it. */
  def addCone(cone: HandleCone): Unit = {
    val ahead = own(2)
    // right in the picture; a cone that points there itself has its ball above
    val along = ahead.antiDotI(view.right)
    asideOfCone(0) = if (Math.abs(along) < HandleShapes.mostSideways) (view.right - ahead * along).normalizedByNorm else (view.up - ahead * ahead.antiDotI(view.up)).normalizedByNorm
    val far = Math.max(cone.length, HandleShapes.ballsFrom * metres)
    val (cos, sin) = (Math.cos(cone.angle), Math.sin(cone.angle))
    val number = PlaceHandle.OpenCone.ordinal - PlaceHandle.PullX.ordinal
    balls(number) = middle(0) + (ahead * (cos * far) + asideOfCone(0) * (sin * far))

    val back = cone.length - far
    val opacity = open(PlaceHandle.OpenCone, sine = 1, isHeld = false)
    addAt(HandleShapes.nobody, number, (ahead.x * cos + asideOfCone(0).x * sin) * back, (ahead.y * cos + asideOfCone(0).y * sin) * back, (ahead.z * cos + asideOfCone(0).z * sin) * back,
      HandleShapes.trackWidth, HandleShapes.trackOpacity, HandleShapes.cubePaint)
    addAt(PlaceHandle.OpenCone.ordinal, number, 0, 0, 0, HandleShapes.ballWidth, opacity, paintOf(PlaceHandle.OpenCone, HandleShapes.litPaint))
  }

  def sideOfCone: Pga3dVector = asideOfCone(0)

  def ballOf(handle: PlaceHandle): Pga3dPoint = balls(handle.ordinal - PlaceHandle.PullX.ordinal)

  /** the one that is held, and how far it went; nothing for a move with the mouse wherever it goes */
  def addHeld(drag: HandleDrag): Unit = {
    val handle = drag.handle
    val i = handle.axis
    if (handle.isSquare && drag.along == HandleAxes.OfView) ()
    else if (handle.isArrow) {
      addTrack(handle, i, drag)
      addArrow(i, isHeld = true)
    } else if (handle.isSquare) {
      addTrack(handle, (i + 1) % 3, drag)
      addTrack(handle, (i + 2) % 3, drag)
      addSquare(i, isHeld = true)
    } else if (handle.isRing) {
      addRing(i, isWhole = true)
      addTurned(handle, drag)
    } else if (handle.isPull) {
      addTrack(handle, i, drag)
      line(handle.ordinal, 0, 0, 0, 0, 0, 0, HandleShapes.ballWidth, opacity = 1, paintOf(handle, i))
    } else if (handle == PlaceHandle.OpenCone) {
      val (angle, far) = (drag.opened(drag.cone.nn.angle), (drag.anchor - middle(0)).norm)
      val ball = drag.axes(2) * (Math.cos(angle) * far) + drag.across * (Math.sin(angle) * far)
      line(handle, Pga3dVector(0, 0, 0), ball, HandleShapes.trackWidth, HandleShapes.trackOpacity, HandleShapes.litPaint)
      line(handle, ball, ball, HandleShapes.ballWidth, 1, HandleShapes.litPaint)
    } else {
      if (handle.isStretch) for (axis <- FastRange(3)) if (axis == i != handle.isPlaneStretch) addTrack(handle, axis, drag)
      addCube()
    }
  }

  /** The one at a pixel, or at most `reach` beside its edge; null for none. Where two cross it is the one in whose middle the pixel is, by the width of each. */
  def nearest(mouse: HandleView, x: Double, y: Double, reach: Double): PlaceHandle | Null = {
    var least = 1.0
    var found = -1
    for (i <- FastRange(lines.size)) {
      val line = lines(i)
      val handle = line.handle.toInt
      if (isOpen(handle)) {
        val beside = HandleShapes.pixelsTo(line, mouse, x, y) / ((0.5 * line.width + reach) * pixels)
        if (beside < least) {
          least = beside
          found = handle
        }
      }
    }
    if (found < 0) null else PlaceHandle.at(found)
  }

  /** They are drawn close before the eye and as large in the picture as they are at their place: so no thing covers them. */
  def draw(into: Lines): Unit = {
    val eye = view.eye
    val ahead = view.ahead(middle(0) - eye)
    // of a view from afar the picture begins just before the things
    val share = Math.min(HandleShapes.drawnAt * view.near, (view.near + ahead) / 2) / ahead
    for (i <- FastRange(lines.size)) {
      val line = lines(i)
      into.add(eye + (line.from - eye) * share, eye + (line.to - eye) * share, HandleShapes.paints(line.paint.toInt).withOpacity(line.opacity), line.width * pixels)
    }
  }

  /** 1 for an axis that points at the eye, -1 for one that points away */
  private def towardsEye(axis: Int): Double = axes(axis).antiDotI((view.eye - middle(0)).normalizedByNorm)

  /** in radii of a ring */
  private inline def add(handle: PlaceHandle, inline from: Pga3dVector, inline to: Pga3dVector, width: Double, opacity: Double, paint: Int): Unit =
    line(handle, from * metres, to * metres, width, opacity, paintOf(handle, paint))

  private def paintOf(handle: PlaceHandle, own: Int): Int = if (handle == lit) HandleShapes.litPaint else own

  /** in metres */
  private inline def line(handle: PlaceHandle, inline from: Pga3dVector, inline to: Pga3dVector, width: Double, opacity: Double, paint: Int): Unit = {
    val (a, b) = (from, to)
    line(handle.ordinal, a.x, a.y, a.z, b.x, b.y, b.z, width, opacity, paint)
  }

  /** by numbers: a call that HotSpot does not inline would make an object of each vector */
  private def line(handle: Int, fromX: Double, fromY: Double, fromZ: Double, toX: Double, toY: Double, toZ: Double, width: Double, opacity: Double, paint: Int): Unit =
    lines += HandleLine(middle(0) + Pga3dVector(fromX, fromY, fromZ), middle(0) + Pga3dVector(toX, toY, toZ), width, opacity, paint, handle)

  /** from a ball */
  private def addAt(handle: Int, ball: Int, byX: Double, byY: Double, byZ: Double, width: Double, opacity: Double, paint: Int): Unit =
    lines += HandleLine(balls(ball), balls(ball) + Pga3dVector(byX, byY, byZ), width, opacity, paint, handle)

  private def addArrows(areNear: Boolean): Unit = for (i <- FastRange(3)) {
    if (towardsEye(i) >= 0 == areNear) addArrow(i, isHeld = false)
  }

  private def addArrow(axis: Int, isHeld: Boolean): Unit = {
    val handle = PlaceHandle.at(PlaceHandle.MoveX.ordinal + axis)
    val along = axes(axis)
    val cos = towardsEye(axis)
    val opacity = open(handle, Math.sqrt(Math.max(0.0, 1 - cos * cos)), isHeld)
    add(handle, along * (if (isHeld) 0.0 else HandleShapes.shaftFrom), along * HandleShapes.shaftTo, HandleShapes.shaftWidth, opacity, axis)
    // a cone of round lines, each thinner than the one before
    for (i <- FastRange(HandleShapes.headParts)) {
      val part = HandleShapes.headLength / HandleShapes.headParts
      val from = HandleShapes.shaftTo + i * part
      add(handle, along * from, along * (from + part), HandleShapes.headWidth * (1 - i.toDouble / HandleShapes.headParts), opacity, axis)
    }
  }

  private def addSquare(axis: Int, isHeld: Boolean): Unit = {
    val handle = PlaceHandle.at(PlaceHandle.MoveYZ.ordinal + axis)
    val (a, b) = (axes((axis + 1) % 3), axes((axis + 2) % 3))
    val opacity = open(handle, Math.abs(towardsEye(axis)), isHeld)
    val (from, to) = (HandleShapes.squareFrom, HandleShapes.squareTo)
    for (i <- FastRange(HandleShapes.squareParts)) {
      val width = (to - from) / HandleShapes.squareParts
      val across = from + (i + 0.5) * width
      add(handle, a * from + b * across, a * to + b * across, width, opacity * HandleShapes.fillOpacity, axis)
    }
    add(handle, a * from + b * from, a * to + b * from, HandleShapes.edgeWidth, opacity, axis)
    add(handle, a * to + b * from, a * to + b * to, HandleShapes.edgeWidth, opacity, axis)
    add(handle, a * to + b * to, a * from + b * to, HandleShapes.edgeWidth, opacity, axis)
    add(handle, a * from + b * to, a * from + b * from, HandleShapes.edgeWidth, opacity, axis)
  }

  /** @param isWhole with the half behind the middle */
  private def addRing(axis: Int, isWhole: Boolean): Unit = {
    val handle = PlaceHandle.at(PlaceHandle.TurnX.ordinal + axis)
    val toEye = (view.eye - middle(0)).normalizedByNorm
    isOpen(handle.ordinal) = true
    for (i <- FastRange(HandleShapes.ringParts)) {
      val (from, to) = (corner(axis, i), corner(axis, i + 1))
      if (isWhole) line(handle, from * metres, to * metres, HandleShapes.ringWidth, HandleShapes.trackOpacity, axis)
      else if ((from + to).antiDotI(toEye) > 2 * HandleShapes.ringBehind) add(handle, from, to, HandleShapes.ringWidth, 1, axis)
    }
  }

  private def addCube(): Unit = {
    val half = HandleShapes.cubeHalf
    isOpen(PlaceHandle.Scale.ordinal) = true
    add(PlaceHandle.Scale, Pga3dVector(0, 0, 0), Pga3dVector(0, 0, 0), 2 * half, 1, HandleShapes.cubePaint)
    for (i <- FastRange(3)) {
      val (along, a, b) = (axes(i) * half, axes((i + 1) % 3) * half, axes((i + 2) % 3) * half)
      for (corner <- FastRange(4)) {
        val aside = a * (if ((corner & 1) == 0) 1.0 else -1.0) + b * (if ((corner & 2) == 0) 1.0 else -1.0)
        add(PlaceHandle.Scale, aside - along, aside + along, HandleShapes.cubeWidth, 1, HandleShapes.cubePaint)
      }
    }
  }

  /** the line on which a thing goes, through where it was, and the way that it has gone */
  private def addTrack(handle: PlaceHandle, axis: Int, drag: HandleDrag): Unit = {
    val from = drag.anchor - middle(0)
    val far = axes(axis) * (view.distance(view.eye - middle(0)) * HandleShapes.trackLength)
    line(handle, from - far, from + far, HandleShapes.trackWidth, HandleShapes.trackOpacity, axis)
    line(handle, from, Pga3dVector(0, 0, 0), HandleShapes.trackWidth, 1, HandleShapes.litPaint)
  }

  /** the radii at which it was taken and at which it is now, the arc between them, a mark for every 5 degrees and a longer one for 15 */
  private def addTurned(handle: PlaceHandle, drag: HandleDrag): Unit = {
    val (axis, begin, angle) = (handle.axis, drag.takenAngle, Math.clamp(drag.amount, -2 * Math.PI, 2 * Math.PI))
    val arcs = Math.ceil(Math.abs(angle) / HandleShapes.ringPart).toInt
    for (i <- FastRange(arcs)) {
      add(handle, onRing(axis, begin + i * angle / arcs), onRing(axis, begin + (i + 1) * angle / arcs), HandleShapes.arcWidth, 1, axis)
    }
    val marks = (Math.abs(angle) / HandleShapes.markPart + 1e-6).toInt
    FastRange.cfor(1, _ <= marks, _ + 1) { i =>
      val mark = onRing(axis, begin + i * HandleShapes.markPart * Math.signum(angle))
      add(handle, mark * (if (i % 3 == 0) HandleShapes.longMark else HandleShapes.shortMark), mark, HandleShapes.trackWidth, 1, axis)
    }
    add(handle, Pga3dVector(0, 0, 0), onRing(axis, begin), HandleShapes.trackWidth, 1, axis)
    add(handle, Pga3dVector(0, 0, 0), onRing(axis, begin + angle), HandleShapes.ringWidth, 1, axis)
  }

  /** of the polygon that a ring is */
  private def corner(axis: Int, number: Int): Pga3dVector =
    axes((axis + 1) % 3) * HandleShapes.cosines(number) + axes((axis + 2) % 3) * HandleShapes.cosines((number + HandleShapes.ringParts * 3 / 4) % HandleShapes.ringParts)

  private def onRing(axis: Int, angle: Double): Pga3dVector = axes((axis + 1) % 3) * Math.cos(angle) + axes((axis + 2) % 3) * Math.sin(angle)

  /** One seen from its end has nowhere to be dragged: it fades and is not taken.
   *
   * @param sine of the angle between it and the look
   * @return its opacity */
  private def open(handle: PlaceHandle, sine: Double, isHeld: Boolean): Double = {
    isOpen(handle.ordinal) = sine >= HandleShapes.leastSine
    if (isHeld) 1 else Math.clamp((sine - HandleShapes.goneSine) / (HandleShapes.fullSine - HandleShapes.goneSine), 0.0, 1.0)
  }
}


private[engine] object HandleShapes {
  inline val shaftFrom = 0.2
  inline val shaftTo = 1.18
  inline val shaftWidth = 0.035
  /** beyond the rings, so that it is never a ring that is taken there */
  inline val headLength = 0.24
  inline val headWidth = 0.15
  inline val headParts = 6
  inline val squareFrom = 0.4
  inline val squareTo = 0.68
  inline val squareParts = 4
  inline val edgeWidth = 0.02
  inline val fillOpacity = 0.35
  inline val ringWidth = 0.03
  inline val ringParts = 64
  inline val ringPart = 2 * Math.PI / 64
  /** of the corners of a ring, the first once more at the end */
  val cosines: Array[Double] = Array.tabulate(ringParts + 1)(i => Math.cos(i * ringPart))
  /** how far behind the middle a ring still is seen, so that one seen from the front is whole */
  inline val ringBehind = -0.12
  inline val cubeHalf = 0.06
  inline val cubeWidth = 0.06
  /** beyond the heads of the arrows */
  inline val ballsFrom = 1.9
  inline val ballWidth = 0.17
  /** cosine to the right of the picture up to which the ball of a cone is there */
  inline val mostSideways = 0.9
  inline val trackWidth = 0.015
  inline val trackOpacity = 0.6
  /** ways from the eye to the middle */
  inline val trackLength = 100.0
  inline val arcWidth = 0.06
  inline val markPart = Math.PI / 36
  inline val shortMark = 0.9
  inline val longMark = 0.8

  /** sines of 5, 12 and 20 degrees */
  inline val goneSine = 0.087
  inline val leastSine = 0.208
  inline val fullSine = 0.342

  /** in ways from the eye to where a picture begins */
  inline val drawnAt = 3.0

  /** in the place of a handle: a line that is only seen */
  val nobody: Int = PlaceHandle.count

  inline val cubePaint = 3
  inline val litPaint = 4
  /** those of the axes first */
  val paints: Array[LineColor] = Array(LineColor(0.95, 0.2, 0.2), LineColor(0.35, 0.8, 0.15), LineColor(0.25, 0.45, 1), LineColor(0.85, 0.85, 0.85), LineColor(1, 0.85, 0.1))

  /** infinite for a line that is not before the eye */
  private def pixelsTo(line: HandleLine, mouse: HandleView, x: Double, y: Double): Double = {
    val (from, to) = (line.from - mouse.eye, line.to - mouse.eye)
    if (mouse.ahead(from) <= mouse.near || mouse.ahead(to) <= mouse.near) return Double.PositiveInfinity

    val (fromX, fromY) = (mouse.x(from), mouse.y(from))
    val (alongX, alongY) = (mouse.x(to) - fromX, mouse.y(to) - fromY)
    val square = alongX * alongX + alongY * alongY
    val share = if (square > 0) Math.clamp(((x - fromX) * alongX + (y - fromY) * alongY) / square, 0.0, 1.0) else 0.0
    Math.hypot(x - fromX - share * alongX, y - fromY - share * alongY)
  }
}
