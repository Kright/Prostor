package me.kright.prostor.nature

import me.kright.gametools.mathutil.Bisection
import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import scala.collection.immutable.ArraySeq

/** A [[Bridge]] as it lies on a land.
 *
 * @param line  the road that goes over it
 * @param first number of the point of the line at which it begins
 * @param last  that of its end; past the last point of a closed road the numbers go on */
final class RoadBridge private[nature](val bridge: Bridge, val line: RoadLine, land: Land, first: Int, last: Int) {
  private val count = line.count
  private val level = line.level
  /** metres along the line; `to` is the lesser one if a closed road begins on the bridge */
  val from: Double = line.metres(first)
  val to: Double = line.metres(line.onLine(last))
  val length: Double = if (to > from) to - from else to + line.length - from
  /** metres from the middle to its sides, more than half of the road */
  val halfWidth: Double = line.edge
  /** metres from the middle to the rails */
  val railAt: Double = halfWidth - RoadBridge.railIn
  /** least and greatest x and z of each `ofPart` segments, one after another */
  private val parts: Array[Double] = (first until last by RoadBridge.ofPart).flatMap { start =>
    val corners = (start to Math.min(start + RoadBridge.ofPart, last)).map(line.onLine).map(i => (level(2 * i), level(2 * i + 1)))
    Seq(corners.map(_._1).min - halfWidth, corners.map(_._1).max + halfWidth, corners.map(_._2).min - halfWidth, corners.map(_._2).max + halfWidth)
  }.toArray

  /** As evenly as roads and bridges below let them stand. */
  lazy val piers: ArraySeq[BridgePier] = {
    val spans = if (bridge.piers == 0) 1 else Math.ceil(length / bridge.piers - 1e-6).toInt
    val step = length / spans
    val shifts = 0 +: (1 to (step / 3).toInt).flatMap(metres => Seq(metres, -metres))
    ArraySeq.from((1 until spans).flatMap(i => shifts.iterator.map(shift => piersAt(from + i * step + shift)).find(_.nonEmpty)).flatten)
  }

  /** none if one of them cannot stand there */
  private def piersAt(along: Double): Seq[BridgePier] = {
    val abreast = Math.ceil(line.road.width / RoadBridge.ofPier).toInt
    val radius = Math.clamp(0.1 + 0.06 * line.road.width / abreast, 0.25, 0.8)
    val made = for (i <- 0 until abreast) yield {
      val aside = ((i + 0.5) / abreast - 0.5) * line.road.width
      val top = line.place(if (along > line.length) along - line.length else along, aside).pose.origin
      val ground = land.height(top.x, top.z)
      val underside = top.y - bridge.deck
      val isFree = top.y - ground > RoadBridge.lowest && land.floor(top.x, underside - 1, top.z) <= ground &&
        land.roadLines.forall(road => land.fromRoad(road, top.x, top.z) > radius + RoadBridge.fromPier)
      if (isFree) BridgePier(Pga3dPoint(top.x, ground, top.z), underside - ground, radius) else null
    }
    if (made.contains(null)) Seq.empty else made.map(_.nn)
  }

  /** the place of the line whose deck is under a point or `up` metres over it at most, the highest of several; -1 for none */
  private[nature] def placeUnder(x: Double, y: Double, z: Double, up: Double): Double = {
    var found = -1.0
    var height = Double.NegativeInfinity
    var least = Double.PositiveInfinity
    eachNear(x, z, 0) { (i, isFirst, isLast) =>
      val dx = level(2 * i + 2) - level(2 * i)
      val dz = level(2 * i + 3) - level(2 * i + 1)
      val metres = Math.sqrt(dx * dx + dz * dz)
      val along = ((x - level(2 * i)) * dx + (z - level(2 * i + 1)) * dz) / metres
      val aside = line.toLeft(x, z, i)
      if (Math.abs(aside) <= halfWidth && along >= -before(i, metres, isFirst) && along <= metres + after(i, metres, isLast)) {
        val share = Math.clamp(along / metres, 0.0, RoadLine.beforeNext)
        val high = line.roadHeight(i, share, aside)
        val off = Math.abs(along - share * metres) + Math.abs(aside)
        // of two neighbours the nearer one, else the higher
        if (high <= y + up && (high > height + 1 || (high > height - 1 && off < least))) {
          found = i + share
          height = high
          least = off
        }
      }
    }
    found
  }

  /** Metres along a ray to the deck, from above, from below or from aside; infinity if it is not met `within` so many. */
  private[nature] def hit(from: Pga3dPoint, way: Pga3dVector, within: Double): Double = {
    var found = within
    var part = 0
    while (4 * part < parts.length) {
      if (meets(from, way, found, part)) {
        var n = first + part * RoadBridge.ofPart
        val end = Math.min(n + RoadBridge.ofPart, last)
        while (n < end) {
          found = Math.min(found, hitPiece(from, way, found, n % count, n == first, n == last - 1))
          n += 1
        }
      }
      part += 1
    }
    if (found < within) found else Double.PositiveInfinity
  }

  private def hitPiece(from: Pga3dPoint, way: Pga3dVector, within: Double, i: Int, isFirst: Boolean, isLast: Boolean): Double = {
    val metres = line.metres(i + 1) - line.metres(i)
    val aheadX = (level(2 * i + 2) - level(2 * i)) / metres
    val aheadZ = (level(2 * i + 3) - level(2 * i + 1)) / metres
    val along = (from.x - level(2 * i)) * aheadX + (from.z - level(2 * i + 1)) * aheadZ
    val aside = line.toLeft(from.x, from.z, i)
    val alongWay = way.x * aheadX + way.z * aheadZ
    val asideWay = way.x * aheadZ - way.z * aheadX
    // where it is over or under the piece
    val low = -before(i, metres, isFirst)
    val high = metres + after(i, metres, isLast)
    var in = 0.0
    var out = within
    if (alongWay != 0) {
      in = Math.max(in, Math.min((low - along) / alongWay, (high - along) / alongWay))
      out = Math.min(out, Math.max((low - along) / alongWay, (high - along) / alongWay))
    } else if (along < low || along > high) return Double.PositiveInfinity
    if (asideWay != 0) {
      in = Math.max(in, Math.min((-halfWidth - aside) / asideWay, (halfWidth - aside) / asideWay))
      out = Math.min(out, Math.max((-halfWidth - aside) / asideWay, (halfWidth - aside) / asideWay))
    } else if (Math.abs(aside) > halfWidth) return Double.PositiveInfinity
    if (in > out) return Double.PositiveInfinity

    def over(far: Double): Double =
      from.y + way.y * far - line.roadHeight(i, Math.clamp((along + alongWay * far) / metres, 0.0, 1.0), aside + asideWay * far)

    val atFirst = over(in)
    val atLast = over(out)
    if (atFirst > 0) if (atLast > 0) Double.PositiveInfinity else Bisection.search(in, out, tolerance = 0.001)(over(_) > 0)
    else if (atFirst >= -bridge.deck) in
    else if (atLast < -bridge.deck) Double.PositiveInfinity
    else Bisection.search(in, out, tolerance = 0.001)(over(_) < -bridge.deck)
  }

  /** whether a ray passes over or under a part */
  private def meets(from: Pga3dPoint, way: Pga3dVector, within: Double, part: Int): Boolean = {
    // zero times infinity would be no number
    val byX = 1 / (if (Math.abs(way.x) < 1e-12) 1e-12 else way.x)
    val byZ = 1 / (if (Math.abs(way.z) < 1e-12) 1e-12 else way.z)
    val (x0, x1) = ((parts(4 * part) - from.x) * byX, (parts(4 * part + 1) - from.x) * byX)
    val (z0, z1) = ((parts(4 * part + 2) - from.z) * byZ, (parts(4 * part + 3) - from.z) * byZ)
    Math.max(Math.max(Math.min(x0, x1), Math.min(z0, z1)), 0) <= Math.min(Math.min(Math.max(x0, x1), Math.max(z0, z1)), within)
  }

  /** metres to its side from a place over it, under it or beside it, below zero within it; infinity from farther than `within` */
  private[nature] def fromSide(x: Double, z: Double, within: Double): Double = {
    val place = nearest(x, z, within)
    if (place < 0) Double.PositiveInfinity else Math.abs(line.aside(x, z, place)) - halfWidth
  }

  /** The ground for a picture whose cells are `cell` metres wide: beside a deck, before the ground at its ends, it is held under it, or a cell between a hill and the bank would lie across the road. */
  private[nature] def heldUnder(x: Double, z: Double, height: Double, cell: Double): Double = {
    val place = nearest(x, z, cell)
    if (place < 0) height else {
      val i = place.toInt
      val aside = line.toLeft(x, z, i)
      val isPastEnd = i == first % count && place - i <= 0 || i == (last - 1) % count && place - i >= RoadLine.beforeNext
      if (isPastEnd) height else Math.min(height, line.roadHeight(i, place - i, Math.clamp(aside, -halfWidth, halfWidth)) - RoadLine.underDeck)
    }
  }

  /** 0 to 1, how much of the sky it hides from a place on the ground: as much as a level strip so wide and long does */
  private[nature] def skyHidden(x: Double, y: Double, z: Double): Double = {
    val place = nearest(x, z, RoadBridge.shades)
    if (place < 0) return 0
    val i = place.toInt
    val aside = line.toLeft(x, z, i)
    val over = line.roadHeight(i, place - i, Math.clamp(aside, -halfWidth, halfWidth)) - y
    if (over <= 0) return 0
    val up = Math.max(over - bridge.deck, 0.1)
    val gone = line.metresTo(place) - from
    val along = if (gone < 0) gone + line.length else gone

    /** the sine of the angle from upright to an edge so far aside */
    def lean(far: Double): Double = far / Math.sqrt(far * far + up * up)

    (lean(halfWidth - aside) + lean(halfWidth + aside)) / 2 * (lean(along) + lean(length - along)) / 2 * smoothStep(0.1, 0.6, over)
  }

  /** the place that is nearest on the map, -1 from farther than `within` */
  private def nearest(x: Double, z: Double, within: Double): Double = {
    var found = -1.0
    var least = (halfWidth + within) * (halfWidth + within)
    eachNear(x, z, within) { (i, _, _) =>
      val dx = level(2 * i + 2) - level(2 * i)
      val dz = level(2 * i + 3) - level(2 * i + 1)
      val share = Math.clamp(((x - level(2 * i)) * dx + (z - level(2 * i + 1)) * dz) / (dx * dx + dz * dz), 0.0, RoadLine.beforeNext)
      val acrossX = x - level(2 * i) - share * dx
      val acrossZ = z - level(2 * i + 1) - share * dz
      val far = acrossX * acrossX + acrossZ * acrossZ
      if (far < least) {
        least = far
        found = i + share
      }
    }
    found
  }

  /** metres that a piece goes on before its beginning, so that no wedge is left on the outer side of a bend */
  private def before(i: Int, metres: Double, isEnd: Boolean): Double = if (isEnd) 0 else 1e-6 + 0.6 * halfWidth * metres * Math.abs(line.bends(i))

  private def after(i: Int, metres: Double, isEnd: Boolean): Double = if (isEnd) 0 else 1e-6 + 0.6 * halfWidth * metres * Math.abs(line.bends(i + 1))

  /** the segments of the parts whose sides are within so many metres, and whether it is the first or the last one of the bridge */
  private inline def eachNear(x: Double, z: Double, within: Double)(inline take: (Int, Boolean, Boolean) => Unit): Unit = {
    var part = 0
    while (4 * part < parts.length) {
      if (x >= parts(4 * part) - within && x <= parts(4 * part + 1) + within && z >= parts(4 * part + 2) - within && z <= parts(4 * part + 3) + within) {
        var n = first + part * RoadBridge.ofPart
        val end = Math.min(n + RoadBridge.ofPart, last)
        while (n < end) {
          take(n % count, n == first, n == last - 1)
          n += 1
        }
      }
      part += 1
    }
  }
}


object RoadBridge {
  private given CanEqual[BridgePier | Null, Null] = CanEqual.derived

  /** metres from the side of the deck to a rail */
  private inline val railIn = 0.12
  /** segments that share a box */
  private inline val ofPart = 16
  /** metres of a road that one pier carries */
  private inline val ofPier = 9.0
  /** metres from a pier to a road below */
  private inline val fromPier = 1.0
  /** metres of the road over the ground from which on it has piers */
  private inline val lowest = 2.0
  /** metres beside it where it still hides some of the sky */
  private inline val shades = 25.0
}
