package me.kright.prostor.engine.handle

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.engine.given
import me.kright.prostor.model.Placement

/** A [[PlaceHandle]] that is held, or a key that stands for one. What it does follows from where the mouse is now and where it was at the start, and from nothing between,
 * so nothing adds up; the camera may move meanwhile.
 *
 * @param start  the place before
 * @param radius of a ring, pixels; 0 for a key: then the mouse is anywhere, and goes round the middle of the thing and away from it
 * @param view   through the display under the mouse
 * @param size   of the thing before, for a side that is pulled
 * @param anchor what the mouse has taken: the middle of the thing, or what stands for a side of it
 * @param cone   before, for its edge that is opened: the ball goes on a ring around the thing, from the axis of the cone over `across`
 * @param across a unit vector at a right angle to that axis, zero without a cone */
private[engine] final class HandleDrag(val handle: PlaceHandle, val start: Placement, val along: HandleAxes, radius: Double, view: HandleView, startX: Double, startY: Double,
                                       val size: Pga3dVector | Null, val anchor: Pga3dPoint, val cone: HandleCone | Null, val across: Pga3dVector) {
  /** three unit vectors, kept as they are */
  val axes: FlatArray[Pga3dVector] = FlatArray[Pga3dVector](3)
  along.write(axes, start, view)
  val origin: Pga3dPoint = start.pose.origin
  private val rotor = start.pose.bulk
  /** outwards for a side */
  private val axis = if (isOpening) Pga3dVector.crossRightHanded(axes(2), across) else axes(handle.axis) * (if (handle.isLess) -1.0 else 1.0)
  /** metres across the thing, for a side */
  private val side = if (size == null || !handle.isPull) 0.0 else HandleDrag.along(size, handle.axis)
  /** the other two, so that a turn from `a` to `b` is around `axis` */
  private val a = if (isOpening) axes(2) else axes((handle.axis + 1) % 3)
  private val b = if (isOpening) across else axes((handle.axis + 2) % 3)

  /** A ring that is seen from its edge is a line, and the mouse goes along it. */
  private val isEdge = (handle.isRing || isOpening) && !isByKey && Math.abs(axis.antiDotI((view.eye - origin).normalizedByNorm)) < HandleDrag.edgeCosine
  /** against the clock in the picture is so around the axis too */
  private val isTowardsEye = axis.antiDotI(view.eye - origin) >= 0

  /** a key takes the thing by its middle, wherever the mouse is */
  private val shiftX = if (isByKey) view.x(origin - view.eye) - startX else 0
  private val shiftY = if (isByKey) view.y(origin - view.eye) - startY else 0

  // by `measure`: metres along the handle, metres by `a` and by `b`, radians, or doublings
  private var measuredA, measuredB = 0.0
  measure(view, startX, startY)
  private val takenA = measuredA
  private val takenB = measuredB

  /** radians, without steps */
  private var turned = 0.0
  private var byA, byB = 0.0

  /** on the ring, from the axis after its own */
  val takenAngle: Double = if (isByKey) 0 else if (isEdge) {
    val toEye = view.eye - origin
    Math.atan2(toEye.antiDotI(b), toEye.antiDotI(a))
  } else takenA

  def isByKey: Boolean = radius == 0

  private def isOpening: Boolean = handle == PlaceHandle.OpenCone

  /** metres, radians against the clock for who looks along the arrow from its tip, or how many times larger */
  def amount: Double = if (handle.isSquare) Math.hypot(byA, byB) else if (handle.isTimes) 1 + byA else byA

  /** by it the size is another, and not only the place */
  def isStretched: Boolean = handle.isOfSize && byA != 0

  /** of another thing that stood at `from` and is dragged together with this one: by the stretch alone, not by the cube */
  def stretched(from: Placement, its: Pga3dVector): Pga3dVector = {
    if (!isStretched || isOpening) its
    else if (handle.isPull) Pga3dVector(its.x + pulled(0), its.y + pulled(1), its.z + pulled(2))
    else Pga3dVector(its.x * times(from.pose.axisX), its.y * times(from.pose.axisY), its.z * times(from.pose.axisZ))
  }

  /** the way from the middle of what is stretched to one of the things */
  def stretched(way: Pga3dVector): Pga3dVector = {
    if (!handle.isStretch) way
    else if (handle.isPlaneStretch) way * amount - axis * (axis.antiDotI(way) * byA)
    else way + axis * (axis.antiDotI(way) * byA)
  }

  /** of a cone that had the angle `its` */
  def opened(its: Double): Double = if (isOpening) its + byA else its

  private def pulled(number: Int): Double = if (number == handle.axis) byA else 0

  /** how much longer the stretch makes a unit vector: a thing that is turned does not become askew, each side of it takes its share */
  private def times(own: Pga3dVector): Double = {
    val (square, cosine) = (amount * amount, axis.antiDotI(own))
    val ofAxis = cosine * cosine
    Math.sqrt(if (handle.isPlaneStretch) square + (1 - square) * ofAxis else 1 + (square - 1) * ofAxis)
  }

  /** Stays as it is where the mouse shows no place: above the horizon for a square on the ground.
   *
   * @param steps null for none
   * @return whether [[write]] has another place now */
  def follow(view: HandleView, x: Double, y: Double, steps: PlaceSteps | Null): Boolean = {
    val (oldA, oldB) = (byA, byB)
    if (measure(view, x, y)) change(steps)
    byA != oldA || byB != oldB
  }

  /** [[amount]] by a number and not by the mouse, for an arrow, a ring, a stretch and the cube; a size that is not above 0 changes nothing
   *
   * @return as [[follow]] */
  def set(amount: Double): Boolean = {
    val old = byA
    byA = if (!handle.isTimes) amount else if (amount > 0) amount - 1 else 0
    byA != old
  }

  private def change(steps: PlaceSteps | Null): Unit = {
    val (a, b) = (measuredA - takenA, measuredB - takenB)
    if (isOpening) {
      turn(a)
      val angle = cone.nn.angle
      byA = Math.clamp(if (steps == null) angle + turned else HandleDrag.stepped(angle + turned, steps.turn / 2), Math.min(angle, HandleDrag.leastAngle), Math.PI) - angle
    } else if (handle.isRing) {
      turn(a)
      byA = if (steps == null) turned else HandleDrag.stepped(turned, steps.turn)
    } else if (handle.isTimes) {
      val times = Math.pow(2, a)
      byA = (if (steps == null) times else Math.max(steps.scale, HandleDrag.stepped(times, steps.scale))) - 1
    } else if (handle.isPull) {
      val least = if (steps == null) Math.min(side, HandleDrag.leastSide) else steps.metres
      byA = Math.max(least, if (steps == null) side + a else HandleDrag.stepped(side + a, steps.metres)) - side
    } else {
      byA = if (steps == null) a else HandleDrag.stepped(a, steps.metres)
      byB = if (steps == null) b else HandleDrag.stepped(b, steps.metres)
    }
  }

  /** counts whole turns: of the angles that are as `angle` it is the nearest to the last */
  private def turn(angle: Double): Unit = {
    val least = Math.IEEEremainder(angle, 2 * Math.PI)
    turned = least + 2 * Math.PI * Math.rint((turned - least) / (2 * Math.PI))
  }

  /** the place now, into the first element */
  def write(place: FlatArray[Placement]): Unit = {
    if (byA == 0 && byB == 0) place(0) = start
    else if (handle.isRing) writeTurned(place)
    else if (handle == PlaceHandle.Scale) place(0) = Placement(start.pose, start.scale * (1 + byA))
    else if (handle.isArrow) writeMoved(place, axis, byA, b, 0)
    else if (handle.isPull) writeMoved(place, axis, byA * ofPlace, b, 0)
    else if (handle.isStretch || isOpening) place(0) = start
    else writeMoved(place, a, byA, b, byB)
  }

  /** The thing stands in the middle of its bottom: its place goes half the way of a side, with the bottom all of it, and stays when the top is pulled. */
  private def ofPlace: Double = if (handle.axis != 1) 0.5 else if (handle.isLess) 1 else 0

  /** where the thing is now, or the side that is held, into the first element: by few numbers, while to ask the place for it made 192 bytes a turn now and then */
  def writeOrigin(into: FlatArray[Pga3dPoint]): Unit = {
    into(0) = if (handle.isArrow || handle.isPull) anchor + axis * byA else if (handle.isSquare) origin + a * byA + b * byB else origin
  }

  // methods of their own: HotSpot does not inline all of both into one, and then makes objects of what it calls

  private def writeMoved(place: FlatArray[Placement], one: Pga3dVector, byOne: Double, other: Pga3dVector, byOther: Double): Unit =
    place(0) = Placement(Pga3dTranslator.addVector((origin + one * byOne + other * byOther).toVectorUnsafe).geometric(rotor), start.scale)

  private def writeTurned(place: FlatArray[Placement]): Unit = {
    val (sin, cos) = (Math.sin(byA / 2), Math.cos(byA / 2))
    val turn = Pga3dRotor(s = cos, xy = -axis.z * sin, xz = axis.y * sin, yz = -axis.x * sin)
    place(0) = Placement(Pga3dTranslator.addVector(origin.toVectorUnsafe).geometric(turn.geometric(rotor).normalizedByNorm), start.scale)
  }

  /** false if the pixel tells nothing */
  private def measure(view: HandleView, x: Double, y: Double): Boolean = {
    if (handle.isArrow || handle.isPull) measureAlong(view, x + shiftX, y + shiftY)
    else if (handle.isSquare) measureAcross(view, x + shiftX, y + shiftY)
    else if (isByKey) measureAround(view, x, y)
    else if (isOpening) if (isEdge) measureOpened(view, x, y) else measureAngle(view, x, y)
    else if (handle.isRing) if (isEdge) measureEdge(view, x, y) else measureAngle(view, x, y)
    else {
      measuredA = (x - startX - (y - startY)) / radius
      true
    }
  }

  /** how the mouse goes round the middle of the thing in the picture, or how far from it it is */
  private def measureAround(view: HandleView, x: Double, y: Double): Boolean = {
    val way = origin - view.eye
    if (view.ahead(way) <= view.near) return false

    val (right, up) = (x - view.x(way), view.y(way) - y)
    if (handle.isRing) measuredA = Math.atan2(up, right) * (if (isTowardsEye) 1 else -1)
    // not from zero: a size does not come to nothing in the middle of the thing, and one taken there does not jump
    else measuredA = Math.log(Math.hypot(right, up) + HandleDrag.leastPixels) / Math.log(2)
    true
  }

  /** The place on the arrow's line that is the nearest to the pixel in the picture. */
  private def measureAlong(view: HandleView, x: Double, y: Double): Boolean = {
    val way = anchor - view.eye
    val far = view.ahead(way)
    if (far <= view.near) return false

    val (perX, perY) = (view.moveX(way, axis), view.moveY(way, axis))
    val square = perX * perX + perY * perY
    // metres, if each were as many pixels as the first
    val metres = ((x - view.x(way)) * perX + (y - view.y(way)) * perY) / square
    val rest = far - metres * view.ahead(axis)
    // the line is no line in the picture, or the pixel is by the point where it goes to infinity, or beyond
    if (Math.sqrt(square) * far * view.pixel < HandleDrag.leastSine || rest <= far / HandleView.mostTimes) return false

    measuredA = metres * far / rest
    true
  }

  /** the place on the plane that the pixel sees */
  private def measureAcross(view: HandleView, x: Double, y: Double): Boolean = {
    val way = origin - view.eye
    val ahead = HandleView.dot(way, axis) / view.seenAlong(x, y, axis)
    if (!view.reaches(ahead, way)) return false

    measuredA = view.seenAlong(x, y, a) * ahead - HandleView.dot(way, a)
    measuredB = view.seenAlong(x, y, b) * ahead - HandleView.dot(way, b)
    true
  }

  /** The angle of what the pixel sees on the plane of the ring; where it sees the sky over that plane, of the way there. */
  private def measureAngle(view: HandleView, x: Double, y: Double): Boolean = {
    val way = origin - view.eye
    val share = view.seenAlong(x, y, axis) / HandleView.dot(way, axis)
    val byA = view.seenAlong(x, y, a) - HandleView.dot(way, a) * share
    val byB = view.seenAlong(x, y, b) - HandleView.dot(way, b) * share
    if (byA == 0 && byB == 0) return false

    measuredA = Math.atan2(byB, byA)
    true
  }

  /** The angle at which the ball is over the pixel, where all of its ring is a line in the picture, as of a lamp seen from above: of the two there are the one on the side of the axis where it was. */
  private def measureOpened(view: HandleView, x: Double, y: Double): Boolean = {
    val way = origin - view.eye
    val seen = view.seenAlong(x, y, b)
    // sin(angle) * bySine - cos(angle) * byCosine = seen * ahead - dot, by lengths of the edge
    val (bySine, byCosine) = (1 - seen * view.ahead(b), seen * view.ahead(a))
    val share = Math.clamp((seen * view.ahead(way) - HandleView.dot(way, b)) / ((anchor - origin).norm * Math.hypot(bySine, byCosine)), -1.0, 1.0)
    val (sine, turn) = (Math.asin(share), Math.atan2(byCosine, bySine))
    measuredA = (if (cone.nn.angle - turn <= Math.PI / 2) sine else Math.PI - sine) + turn
    true
  }

  /** a radius of pixels along the edge is a radian */
  private def measureEdge(view: HandleView, x: Double, y: Double): Boolean = {
    val way = origin - view.eye
    // where the point of the ring goes that is the nearest to the eye
    val tangent = Pga3dVector.crossRightHanded(way, axis)
    val (perX, perY) = (view.moveX(way, tangent), view.moveY(way, tangent))
    val pixels = Math.hypot(perX, perY)
    if (!(pixels > 0)) return false

    measuredA = ((x - startX) * perX + (y - startY) * perY) / (pixels * radius)
    true
  }
}


private object HandleDrag {
  inline val edgeCosine = 0.2
  inline val leastSine = 0.03
  inline val leastPixels = 5.0
  /** metres that a side is pulled to at least, if it was not less */
  inline val leastSide = 0.01
  /** radians that a cone is closed to at least, if it was not less: half a degree */
  inline val leastAngle = Math.PI / 360

  def along(size: Pga3dVector, axis: Int): Double = if (axis == 0) size.x else if (axis == 1) size.y else size.z

  private def stepped(value: Double, step: Double): Double = Math.rint(value / step) * step
}
