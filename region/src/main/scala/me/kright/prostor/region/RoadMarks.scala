package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import org.locationtech.jts.geom.Envelope

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** The paint on the streets of a cell: lines between lanes, which end before a junction, stop lines and zebras. */
object RoadMarks {
  /** @param cell    by all of whose streets it is known where junctions are
   * @param streets that get the paint; tunnels among them, and passages through houses, have none */
  def of(cell: RegionCell, streets: ArraySeq[Street], custom: PaintCustom): ArraySeq[RoadMark] = new RoadPainter(cell, custom).marks(streets)
}


/** @param half    of the width of its carriageway
 * @param way     from the node, a unit vector */
private final class JunctionArm(val street: Street, val node: Int, val isForward: Boolean, val way: GroundPoint) {
  val half: Double = street.width / 2
}


/** @param along  metres from the beginning of the street, in the middle of what is left free
 * @param before free on the side of the beginning, metres
 * @param after  on the other */
private final case class PaintGap(along: Double, before: Double, after: Double)


private final class RoadPainter(cell: RegionCell, custom: PaintCustom) {
  private val arms = mutable.LongMap.empty[mutable.ArrayBuffer[JunctionArm]]
  for (street <- cell.streets if street.kind.isForCars && !street.isTunnel; i <- FastRange(street.nodes.length)) {
    val points = street.line.points
    def add(to: Int, isForward: Boolean): Unit = {
      val way = points(to) - points(i)
      arms.getOrElseUpdate(street.nodes(i), mutable.ArrayBuffer.empty) += new JunctionArm(street, i, isForward, way * (1 / way.length))
    }
    if (i > 0) add(i - 1, isForward = false)
    if (i < points.size - 1) add(i + 1, isForward = true)
  }

  private val spots = mutable.LongMap.empty[RegionSpot]
  for (spot <- cell.spots) spots(spot.id) = spot
  /** nodes of streets where feet cross, and how it is painted; null if nobody knows */
  private val crossings = mutable.LongMap.empty[CrossingPaint | Null]
  for (street <- cell.streets if street.kind == StreetKind.Crossing; node <- street.nodes) crossings(node) = street.crossing
  for (spot <- cell.spots if spot.kind == SpotKind.Crossing) {
    val own = spot.crossing
    if (own != null || !crossings.contains(spot.id)) crossings(spot.id) = own
  }

  private val found = ArraySeq.newBuilder[RoadMark]

  def marks(streets: ArraySeq[Street]): ArraySeq[RoadMark] = {
    for (street <- streets if GroundPlan.isRoad(street) && !street.isTunnel && !street.isPassage) paint(street)
    found.result()
  }

  /** a street that is not a mere way to a yard */
  private def isMain(street: Street): Boolean = GroundPlan.isRoad(street) && street.kind != StreetKind.Service

  private def isJunction(node: Long): Boolean = arms.get(node).exists(_.count(arm => isMain(arm.street)) > 2)

  /** how far from the node the carriageways of the others reach along an arm */
  private def reach(own: JunctionArm): Double = {
    var most = 0.0
    for (other <- arms(own.street.nodes(own.node)) if (other ne own) && isMain(other.street)) {
      val sine = Math.abs(own.way.x * other.way.z - own.way.z * other.way.x)
      val cosine = own.way.x * other.way.x + own.way.z * other.way.z
      if (sine > 0.35) most = Math.max(most, (other.half + own.half * Math.abs(cosine)) / sine)
      else if (cosine > 0) most = Math.max(most, 12)
    }
    Math.min(most, 26)
  }

  // by the object: a way that leaves the cell and comes back is two streets of one id
  private val alongsOf = new java.util.IdentityHashMap[Street, Array[Double]]
  private val gapsOf = new java.util.IdentityHashMap[Street, ArraySeq[PaintGap]]
  private val rivals = new java.util.IdentityHashMap[Street, ArraySeq[Street]]
  private val mainStreets = for (street <- cell.streets if isMain(street) && !street.isTunnel) yield (street, RoadPainter.boxOf(street, street.width / 2))

  private def alongs(street: Street): Array[Double] = alongsOf.computeIfAbsent(street, _ => {
    val points = street.line.points
    val alongs = new Array[Double](points.size)
    for (i <- FastRange(1, points.size)) alongs(i) = alongs(i - 1) + (points(i) - points(i - 1)).length
    alongs
  }).nn

  private def isZebra(street: Street, node: Long): Boolean = {
    val crossing = crossings.getOrElse(node, CrossingPaint.Unmarked)
    if (crossing == null) isMain(street) else crossing != CrossingPaint.Unmarked
  }

  /** Is there a stop line at a light or a sign of its own, before a junction? At a node of two ways the one that comes to it has the line. */
  private def isStop(street: Street, i: Int): Boolean = {
    val node = street.nodes(i)
    def isOfOther: Boolean = i == 0 && arms(node).exists(arm => !(arm.street eq street) && !arm.isForward)
    !isJunction(node) && !isOfOther && spots.get(node).exists { spot =>
      val isToStopAt = spot.kind == SpotKind.TrafficLight || spot.kind == SpotKind.StopSign
      isToStopAt && spot.direction != LineDirection.Both && (street.isOneWay || spot.direction != null)
    }
  }

  /** by their place along it */
  private def gaps(street: Street): ArraySeq[PaintGap] = gapsOf.computeIfAbsent(street, _ => {
    val along = alongs(street)
    // the lanes of a ring go on past the streets that come to it
    def isOpen(node: Long): Boolean = isJunction(node) && !street.isRoundabout
    val found = for (i <- ArraySeq.range(0, along.length); node = street.nodes(i) if isOpen(node) || isZebra(street, node) || isStop(street, i)) yield {
      if (isOpen(node)) {
        def ahead(isForward: Boolean): Double = arms(node).find(arm => (arm.street eq street) && arm.node == i && arm.isForward == isForward).fold(0.0)(arm => reach(arm) + 2.2)
        PaintGap(along(i), ahead(false), ahead(true))
      } else if (!isZebra(street, node)) PaintGap(along(i), 0.2, 0.2) else {
        val room = if (crossings(node) == CrossingPaint.Lines || crossings(node) == CrossingPaint.Dots) 2.0 else 2.4
        PaintGap(along(i), room, room)
      }
    }
    found.sortBy(_.along)
  }).nn

  private def paint(street: Street): Unit = {
    val points = street.line.points
    val along = alongs(street)
    val told = street.hasLaneMarks
    val isPainted = (street.surface == StreetSurface.Asphalt || street.surface == StreetSurface.Concrete) && street.kind != StreetKind.Service && (told == null || told)
    for (i <- FastRange(points.size)) {
      val node = street.nodes(i)
      if (isJunction(node)) {
        if (isPainted) for (arm <- arms(node) if (arm.street eq street) && arm.node == i) stopLine(street, points, along, arm, reach(arm) + 2.2)
      } else {
        if (isZebra(street, node)) zebra(street, points, i, crossings(node))
        if (isPainted && isStop(street, i)) stopAt(street, points, along, along(i), isBackward = spots(node).direction == LineDirection.Backward)
      }
    }
    if (isPainted) lines(street)
  }

  /** metres from its middle to the right of the street, of the lines between lanes and whether each parts the two directions */
  private def lanesOf(street: Street): ArraySeq[(offset: Double, isMiddle: Boolean)] = {
    if (!street.hasMarkedLanes) return ArraySeq.empty
    val back = street.lanesAgainst
    for (i <- ArraySeq.range(1, street.lanes)) yield
      (street.lanesMiddle + (i - street.lanes / 2.0) * street.laneWidth, !street.isOneWay && i == (if (custom.isLeftHand) street.lanes - back else back))
  }

  /** The street that goes on from the end of this one, or came to its beginning: maps cut a road into streets at each bridge and sign, of which the paint knows nothing. */
  private def next(street: Street, isForward: Boolean): Street | Null = {
    val node = if (isForward) street.nodes(street.nodes.length - 1) else street.nodes(0)
    if (isJunction(node) || isZebra(street, node)) return null
    val others = arms(node).filter(arm => !(arm.street eq street) && arm.isForward == isForward && isMain(arm.street) && arm.node == (if (isForward) 0 else arm.street.nodes.length - 1))
    if (others.length == 1) others(0).street else null
  }

  /** metres that a line goes on beyond an end of the street, and whether a gap stops it there */
  private def beyond(street: Street, isForward: Boolean): (length: Double, isGap: Boolean) = {
    var length = 0.0
    var at = next(street, isForward)
    var steps = 0
    while (at != null && !(at eq street) && steps < RoadPainter.mostWays) {
      val way = at
      val (whole, own) = (alongs(way).last, gaps(way))
      if (own.nonEmpty) return (length + Math.max(0.0, if (isForward) own.head.along - own.head.before else whole - own.last.along - own.last.after), true)
      length += whole
      at = next(way, isForward)
      steps += 1
    }
    (length, false)
  }

  private def lines(street: Street): Unit = {
    val (along, own) = (alongs(street), gaps(street))
    val length = along.last
    val lanes = lanesOf(street)
    val hasEdges = street.kind == StreetKind.Motorway || street.kind == StreetKind.Trunk
    if (lanes.isEmpty && !hasEdges) return
    val rivals = rivalsOf(street)
    val (before, after) = (beyond(street, isForward = false), beyond(street, isForward = true))
    var from = -before.length
    var isFromGap = before.isGap
    for (k <- 0 to own.length) {
      val (to, isToGap) = if (k < own.length) (own(k).along - own(k).before, true) else (length + after.length, after.isGap)
      def lay(a: Double, b: Double, offset: Double, half: Double, isYellow: Boolean = false): Unit = {
        val (start, end) = (Math.max(a, 0), Math.min(b, length))
        if (end > start) line(street, rivals, start, end, offset, half, isYellow)
      }
      val isStub = isFromGap && isToGap && to - from < 9
      if (to > from + 1 && !isStub) {
        for ((offset, isMiddle) <- lanes) {
          if (isMiddle && custom.hasYellow) for (side <- Vector(-0.13, 0.13)) lay(from, to, offset + side, 0.055, isYellow = true)
          else {
            // whole before a junction
            val (whole, wholeEnd) = (if (isFromGap) Math.min(from + 14, to) else from, if (isToGap) Math.max(to - 14, from) else to)
            val isWhole = wholeEnd <= whole + 6 || isMiddle && (street.kind == StreetKind.Primary || street.lanes > 3)
            if (isWhole) lay(from, to, offset, 0.065) else {
              lay(from, whole, offset, 0.065)
              lay(wholeEnd, to, offset, 0.065)
              val count = Math.max(1, Math.round((wholeEnd - whole - 3) / 9).toInt)
              val pace = (wholeEnd - whole) / (count + 0.35)
              for (i <- FastRange(1, count + 1)) lay(whole + (i - 0.35) * pace, whole + i * pace, offset, 0.065)
            }
          }
        }
        if (hasEdges) for (side <- Vector(-1, 1)) lay(from, to, side * (street.width / 2 - 0.35), 0.08, isYellow = custom.hasYellow && side < 0)
      }
      if (k < own.length) {
        from = Math.max(from, own(k).along + own(k).after)
        isFromGap = true
      }
    }
  }

  /** streets so near beside it that their carriageways lie over each other; those that come to a ring end under its paint */
  private def rivalsOf(street: Street): ArraySeq[Street] = rivals.computeIfAbsent(street, _ => {
    val box = RoadPainter.boxOf(street, street.width / 2)
    for ((other, itsBox) <- mainStreets if !(other eq street) && other.layer == street.layer && (other.isRoundabout || !street.isRoundabout) && itsBox.intersects(box)) yield other
  }).nn

  /** Is the place no more this street's? It is another's if that one goes along and its middle is nearer, or if it goes across and the place is on it: a short way within a junction has no paint.
   *
   * @param own metres from the middle of this street */
  private def isOfRival(at: GroundPoint, way: GroundPoint, own: Double, rivals: ArraySeq[Street], acrossToo: Boolean = true): Boolean = rivals.exists { rival =>
    val points = rival.line.points
    (0 until points.size - 1).exists { i =>
      val along = points(i + 1) - points(i)
      val length = along.length
      val aside = at - points(i)
      val share = (aside.x * along.x + aside.z * along.z) / (length * length)
      val isAlong = Math.abs(along.x * way.z - along.z * way.x) < 0.4 * length
      share >= 0 && share <= 1 && (isAlong || acrossToo) && Math.abs(aside.x * along.z - aside.z * along.x) / length < (if (isAlong) own - 0.3 else rival.width / 2 - 0.5)
    }
  }

  private def line(street: Street, rivals: ArraySeq[Street], from: Double, to: Double, offset: Double, half: Double, isYellow: Boolean): Unit = {
    val (points, along) = (street.line.points, alongs(street))
    if (rivals.isEmpty) {
      line(street.line, along, from, to, offset, half, isYellow)
      return
    }
    val count = Math.ceil((to - from) / 6).toInt
    for (k <- FastRange(count)) {
      val (a, b) = (from + (to - from) * k / count, from + (to - from) * (k + 1) / count)
      val middle = (a + b) / 2
      val i = Math.max(0, along.lastIndexWhere(_ <= middle, along.length - 2))
      val way = (points(i + 1) - points(i)) * (1 / (along(i + 1) - along(i)))
      if (!isOfRival(points(i) + way * (middle - along(i)) + way.right * offset, way, Math.abs(offset), rivals)) line(street.line, along, a, b, offset, half, isYellow)
    }
  }

  /** along the street beside its middle, with bends as it has them */
  private def line(street: GroundLine, alongs: Array[Double], from: Double, to: Double, offset: Double, half: Double, isYellow: Boolean): Unit = {
    val points = street.points
    for (i <- FastRange(points.size - 1)) if (alongs(i + 1) > from && alongs(i) < to) {
      val way = (points(i + 1) - points(i)) * (1 / (alongs(i + 1) - alongs(i)))
      def ends(along: Double, node: Int): (GroundPoint, GroundPoint) = {
        val isAtNode = Math.abs(along - alongs(node)) < 1e-9
        val aside = if (isAtNode) street.rightAt(node) else way.right
        val at = points(i) + way * (along - alongs(i))
        (at + aside * (offset + half), at + aside * (offset - half))
      }
      val (start, end) = (ends(Math.max(from, alongs(i)), i), ends(Math.min(to, alongs(i + 1)), i + 1))
      found += RoadMark(start(0), end(0), end(1), start(1), isYellow)
    }
  }

  /** across the half of a lesser street that comes to a junction */
  private def stopLine(street: Street, points: FlatArray[GroundPoint], alongs: Array[Double], arm: JunctionArm, room: Double): Unit = {
    val others = arms(street.nodes(arm.node)).filter(other => !(other.street eq street) && isMain(other.street))
    val hasLights = others.exists(other => Vector(other, arm).exists(one => one.street.nodes.exists(node => spots.get(node).exists(_.kind == SpotKind.TrafficLight))))
    val isLess = others.exists(other => (other.street.kind.ordinal < street.kind.ordinal || other.street.isRoundabout && !street.isRoundabout) && Math.abs(other.way.x * arm.way.z - other.way.z * arm.way.x) > 0.35)
    val length = alongs(alongs.length - 1)
    val at = if (arm.isForward) alongs(arm.node) + room else alongs(arm.node) - room
    val isComing = !street.isOneWay || !arm.isForward
    if ((isLess || hasLights) && isComing && at > 1 && at < length - 1) across(street, points, alongs, at, isForward = !arm.isForward, half = if (hasLights) 0.2 else 0.15, isBroken = !hasLights)
  }

  private def stopAt(street: Street, points: FlatArray[GroundPoint], alongs: Array[Double], along: Double, isBackward: Boolean): Unit =
    across(street, points, alongs, Math.clamp(along, 0.3, Math.max(0.3, alongs.last - 0.3)), isForward = !isBackward, half = 0.2, isBroken = false)

  /** @param isForward for who goes as the street does */
  private def across(street: Street, points: FlatArray[GroundPoint], alongs: Array[Double], along: Double, isForward: Boolean, half: Double, isBroken: Boolean): Unit = {
    val i = Math.max(0, alongs.lastIndexWhere(_ <= along, alongs.length - 2))
    val way = (points(i + 1) - points(i)) * (1 / (alongs(i + 1) - alongs(i)))
    val at = points(i) + way * (along - alongs(i))
    val middle = lanesOf(street).find(_.isMiddle).fold(0.0)(_.offset)
    if (isOfRival(at, way, 0, rivalsOf(street))) return
    val isRight = isForward != custom.isLeftHand
    val (from, to) = if (street.isOneWay) (-street.width / 2 + 0.3, street.width / 2 - 0.3) else if (isRight) (middle + 0.15, street.width / 2 - 0.3) else (-street.width / 2 + 0.3, middle - 0.15)
    val pieces = if (isBroken) Math.max(1, Math.round((to - from) / 0.9).toInt) else 1
    for (k <- FastRange(pieces)) {
      val (a, b) = (from + (to - from) * k / pieces, from + (to - from) * (k + (if (isBroken) 0.62 else 1.0)) / pieces)
      found += RoadMark.band(at + way.right * a, at + way.right * b, half)
    }
  }

  private def zebra(street: Street, points: FlatArray[GroundPoint], node: Int, how: CrossingPaint | Null): Unit = {
    val (before, after) = (points(Math.max(0, node - 1)), points(Math.min(points.size - 1, node + 1)))
    val way = (after - before) * (1 / Math.max((after - before).length, 1e-9))
    val (at, half) = (points(node), street.width / 2)
    how match {
      case CrossingPaint.Dots | CrossingPaint.Lines =>
        val pieces = if (how == CrossingPaint.Lines) 1 else Math.max(2, Math.round(street.width / 0.8).toInt)
        for (side <- Vector(-1.5, 1.5); k <- FastRange(pieces)) {
          val (from, to) = (-half + street.width * k / pieces, -half + street.width * (k + (if (how == CrossingPaint.Lines) 1.0 else 0.5)) / pieces)
          found += RoadMark.band(at + way * side + way.right * from, at + way * side + way.right * to, if (how == CrossingPaint.Lines) 0.15 else 0.1)
        }
      case CrossingPaint.Surface =>
      case _ =>
        val count = Math.max(2, Math.round((street.width - 0.5) / 1.0).toInt)
        val rivals = rivalsOf(street)
        for (k <- FastRange(count)) {
          val offset = -half + street.width * (k + 0.5) / count
          val aside = way.right * offset
          if (!isOfRival(at + aside, way, Math.abs(offset), rivals, acrossToo = false)) found += RoadMark.band(at + aside - way * 1.7, at + aside + way * 1.7, 0.25)
        }
    }
  }
}


private object RoadPainter {
  private val mostWays = 40

  /** @param around metres more on each side */
  private def boxOf(street: Street, around: Double): Envelope = {
    val box = Jts.box(street.line.points)
    box.expandBy(around)
    box
  }
}
