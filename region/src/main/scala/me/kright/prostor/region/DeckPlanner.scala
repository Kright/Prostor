package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Between two neighbouring nodes.
 *
 * @param steepest slope that it may have */
private final class DeckEdge(val from: Long, val to: Long, val a: GroundPoint, val b: GroundPoint, val id: Long, val width: Double, val layer: Int, val steepest: Double, val isForCars: Boolean, val isRail: Boolean, val isSteps: Boolean,
                             val isForFeet: Boolean, val bridge: BridgeStructure | Null) {
  val length: Double = Math.max((b - a).length, 1e-3)
  /** numbers of its points in all points of decks, 8 m apart at most */
  var points: Array[Int] = Array.empty
  var span: Int = -1

  /** share of the way to where another crosses it; NaN if none does */
  def crossing(c: GroundPoint, d: GroundPoint): Double = {
    val (way, other) = (b - a, d - c)
    val turn = way.cross(other)
    if (Math.abs(turn) < 1e-9) return Double.NaN
    val start = c - a
    val (share, there) = (start.cross(other) / turn, start.cross(way) / turn)
    if (share >= 0 && share <= 1 && there >= 0 && there <= 1) share else Double.NaN
  }
}


private final class DeckPlanner(cells: ArraySeq[RegionCell], heights: RegionHeights) {
  private val decks = mutable.LinkedHashMap.empty[(Long, Long), DeckEdge]
  private val grounded = mutable.LinkedHashMap.empty[(Long, Long), DeckEdge]
  /** ways of the ground that end at a node */
  private val atNode = mutable.LongMap.empty[mutable.ArrayBuffer[DeckEdge]]
  private val deckAtNode = mutable.LongMap.empty[mutable.ArrayBuffer[DeckEdge]]
  private val ways = mutable.HashSet.empty[Long]

  private val places = mutable.ArrayBuffer.empty[GroundPoint]
  private val links = mutable.ArrayBuffer.empty[mutable.ArrayBuffer[(to: Int, length: Double, steepest: Double)]]
  private var beside: Array[Array[Int]] = Array.empty
  private val pointOfNode = mutable.LongMap.empty[Int]

  def result: BridgeDecks = {
    collect()
    if (decks.isEmpty) return BridgeDecks.none
    makePoints()
    val count = places.length
    val land = Array.tabulate(count)(i => heights.land(places(i).x, places(i).z))
    val isFixed = new Array[Boolean](count)
    for ((node, point) <- pointOfNode) isFixed(point) = isOnGround(node)
    val toGround = spread(Array.tabulate(count)(i => if (isFixed(i)) 0.0 else Double.PositiveInfinity), (length, _) => length)
    val start = Array.tabulate(count)(i => if (toGround(i) < Double.PositiveInfinity) land(i) else land(i) + 5)
    def bySlope(leeway: Double): Array[Double] = spread(Array.tabulate(count)(i => if (isFixed(i)) land(i) else Double.PositiveInfinity), (length, steepest) => length * steepest * leeway)
    // where the ground at its two ends differs by more than the slope, straight from the one to the other
    beside = Array.fill(count)(Array.empty)
    val straight = pulledTight(start, isFixed, most = Array.fill(count)(Double.PositiveInfinity), held = Array.fill(count)(Double.NegativeInfinity))
    def orStraight(heights: Array[Double]): Array[Double] = Array.tabulate(count)(i => Math.max(heights(i), straight(i)))
    // what has to be cleared is cleared within the slope; the way there may be a little steeper, or rounding would take of the 5 m
    val (most, utmost) = (orStraight(bySlope(leeway = 1)), orStraight(bySlope(leeway = 1.25)))
    findBeside()
    val overGround = crossings(land, most)
    val first = stretched(start, isFixed, most, utmost, needs(overGround, land, null))
    val y = stretched(start, isFixed, most, utmost, needs(overGround, land, first))

    val spans = new SpanPlanner(decks.values, deckAtNode, cells, node => isOnGround(node))
    val pieces = mutable.HashMap.empty[(Long, Long), DeckPiece]
    for ((key, edge) <- decks) {
      val points = FlatArray[DeckPoint](edge.points.length)
      for (k <- FastRange(points.size)) {
        val (at, share) = (edge.points(k), k.toDouble / (points.size - 1))
        points(k) = DeckPoint(places(at).x, y(at), places(at).z, Math.min(toGround(at), 1e4), spans.begins(edge) + share * (spans.ends(edge) - spans.begins(edge)))
      }
      pieces(key) = new DeckPiece(edge.span, points)
    }
    new BridgeDecks(spans.all, pieces, ways)
  }

  private def collect(): Unit = {
    val steps = mutable.LinkedHashMap.empty[(Long, Long), DeckEdge]
    for (cell <- cells) {
      for (street <- cell.streets) {
        val steepest = if (street.kind == StreetKind.Steps) 0.6 else if (street.kind.isForCars) 0.07 else if (street.kind == StreetKind.Pedestrian) 0.05 else 0.12
        add(street.line, street.nodes, if (street.isBridge) decks else if (street.kind == StreetKind.Steps && !street.isTunnel) steps else grounded)((from, to, a, b) =>
          new DeckEdge(from, to, a, b, street.id, street.width, if (street.isTunnel) -9 else street.layer, steepest, street.kind.isForCars, isRail = false, street.kind == StreetKind.Steps,
            isForFeet = street.kind == StreetKind.Pedestrian, street.bridge))
      }
      for (rail <- cell.rails) add(rail.line, rail.nodes, if (rail.isBridge) decks else grounded)((from, to, a, b) =>
        new DeckEdge(from, to, a, b, rail.id, 3.4, if (rail.isTunnel) -9 else rail.layer, 0.04, isForCars = true, isRail = true, isSteps = false, isForFeet = false, rail.bridge))
    }
    for (edge <- grounded.values; node <- Vector(edge.from, edge.to)) atNode.getOrElseUpdate(node, mutable.ArrayBuffer.empty) += edge
    for (edge <- decks.values; node <- Vector(edge.from, edge.to)) deckAtNode.getOrElseUpdate(node, mutable.ArrayBuffer.empty) += edge
    // steps up to a bridge are a part of it, or it would come down to their foot
    val leading = steps.values.filter(edge => Vector(edge.from, edge.to).exists(node => deckAtNode.contains(node) && !atNode.contains(node))).map(_.id).toSet
    for ((key, edge) <- steps) {
      if (leading.contains(edge.id)) {
        decks(key) = edge
        ways += edge.id
      }
      for (node <- Vector(edge.from, edge.to)) (if (leading.contains(edge.id)) deckAtNode else atNode).getOrElseUpdate(node, mutable.ArrayBuffer.empty) += edge
    }
  }

  private def add(line: GroundLine, nodes: Array[Long], to: mutable.LinkedHashMap[(Long, Long), DeckEdge])(make: (Long, Long, GroundPoint, GroundPoint) => DeckEdge): Unit =
    for (i <- FastRange(nodes.length - 1)) if (nodes(i) != nodes(i + 1)) {
      if (nodes(i) < nodes(i + 1)) to.getOrElseUpdate((nodes(i), nodes(i + 1)), make(nodes(i), nodes(i + 1), line.points(i), line.points(i + 1)))
      else to.getOrElseUpdate((nodes(i + 1), nodes(i)), make(nodes(i + 1), nodes(i), line.points(i + 1), line.points(i)))
    }

  /** Where a bridge ends, or a street for cars joins it from the ground. A path that joins it in its middle comes up by itself. */
  private def isOnGround(node: Long): Boolean = {
    val (over, below) = (deckAtNode(node), atNode.getOrElse(node, mutable.ArrayBuffer.empty[DeckEdge]))
    if (over.length == 1) return !(over(0).isSteps && below.isEmpty && over(0).layer > 0)
    below.exists(_.isForCars)
  }

  private def makePoints(): Unit = {
    def pointAt(place: GroundPoint): Int = {
      places += place
      links += mutable.ArrayBuffer.empty
      places.length - 1
    }
    for (edge <- decks.values) {
      val pieces = Math.max(1, Math.ceil(edge.length / 8).toInt)
      edge.points = Array.tabulate(pieces + 1) { k =>
        if (k == 0) pointOfNode.getOrElseUpdate(edge.from, pointAt(edge.a)) else if (k == pieces) pointOfNode.getOrElseUpdate(edge.to, pointAt(edge.b)) else pointAt(edge.a + (edge.b - edge.a) * (k.toDouble / pieces))
      }
      for (k <- FastRange(pieces)) {
        val (from, to) = (edge.points(k), edge.points(k + 1))
        links(from) += ((to, edge.length / pieces, edge.steepest))
        links(to) += ((from, edge.length / pieces, edge.steepest))
      }
    }
  }

  /** the least sum of a value somewhere and of what it costs to come from there */
  private def spread(from: Array[Double], cost: (Double, Double) => Double): Array[Double] = {
    val least = from.clone
    val next = mutable.PriorityQueue.empty[(Double, Int)](using Ordering.by[(Double, Int), Double](_(0)).reverse)
    for (i <- FastRange(least.length)) if (least(i) < Double.PositiveInfinity) next.enqueue((least(i), i))
    while (next.nonEmpty) {
      val (value, at) = next.dequeue()
      if (value <= least(at)) for (link <- links(at)) {
        val there = value + cost(link.length, link.steepest)
        if (there < least(link.to) - 1e-9) {
          least(link.to) = there
          next.enqueue((there, link.to))
        }
      }
    }
    least
  }

  /** points of other streets on the same deck, which must be as high */
  private def findBeside(): Unit = {
    val side = DeckPlanner.deckWidth
    val squares = mutable.HashMap.empty[(Int, Int, Int), mutable.ArrayBuffer[(point: Int, edge: DeckEdge)]]
    def squareOf(point: Int, edge: DeckEdge): (Int, Int, Int) = (Math.floor(places(point).x / side).toInt, Math.floor(places(point).z / side).toInt, edge.layer)
    for (edge <- decks.values if !edge.isSteps; point <- edge.points) squares.getOrElseUpdate(squareOf(point, edge), mutable.ArrayBuffer.empty) += ((point, edge))
    beside = Array.fill(places.length)(Array.empty)
    for (edge <- decks.values if !edge.isSteps; point <- edge.points) {
      val (x, z, layer) = squareOf(point, edge)
      val near = for (dx <- -1 to 1; dz <- -1 to 1; other <- squares.getOrElse((x + dx, z + dz, layer), mutable.ArrayBuffer.empty) if (other.edge ne edge) && isAcross(edge, places(other.point) - places(point))) yield other.point
      beside(point) = near.distinct.toArray
    }
  }

  private def isAcross(edge: DeckEdge, aside: GroundPoint): Boolean = {
    val way = (edge.b - edge.a) * (1 / edge.length)
    val along = aside.x * way.x + aside.z * way.z
    Math.abs(along) < 4.5 && aside.length > 0.5 && aside.length < DeckPlanner.deckWidth
  }

  /** From ground to ground as a rope that is pulled tight over all that it has to clear, then rounded; a bridge that touches the ground nowhere stays near where it starts. */
  private def stretched(start: Array[Double], isFixed: Array[Boolean], most: Array[Double], utmost: Array[Double], need: Array[Double]): Array[Double] = {
    // who is on the way to something high is on its slope already
    val below = spread(need.map(-_), (length, steepest) => length * steepest)
    val held = Array.tabulate(start.length)(i => Math.min(-below(i), most(i)))
    val y = pulledTight(start, isFixed, utmost, held)
    // rounding takes from the top: once more, higher by as much
    pulledTight(start, isFixed, utmost, Array.tabulate(start.length)(i => Math.min(held(i) + Math.max(0, held(i) - y(i)), utmost(i))))
  }

  /** @param most as high as the slope from the ground allows */
  private def pulledTight(start: Array[Double], isFixed: Array[Boolean], most: Array[Double], held: Array[Double]): Array[Double] = {
    val y = Array.tabulate(start.length)(i => if (isFixed(i)) start(i) else Math.max(start(i), held(i)))
    def pull(i: Int, isHeld: Boolean, share: Double): Unit = if (!isFixed(i)) {
      var (sum, weight) = (0.0, 0.0)
      for (link <- links(i)) {
        sum += y(link.to) / link.length
        weight += 1 / link.length
      }
      // a ramp from the ground beside a viaduct is not on it yet
      for (other <- beside(i) if Math.abs(y(other) - y(i)) < DeckPlanner.storey) {
        sum += y(other) * 0.4
        weight += 0.4
      }
      if (weight > 0) {
        val pulled = Math.min(y(i) + share * (sum / weight - y(i)), most(i))
        y(i) = if (isHeld) Math.max(held(i), pulled) else pulled
      }
    }
    def sweeps(count: Int, isHeld: Boolean, share: Double): Unit = for (_ <- FastRange(count)) {
      for (i <- FastRange(y.length)) pull(i, isHeld, share)
      for (i <- FastRange(y.length)) pull(y.length - 1 - i, isHeld, share)
    }
    sweeps(250, isHeld = true, share = 1.5)
    sweeps(30, isHeld = true, share = 1)
    sweeps(5, isHeld = false, share = 0.6)
    y
  }

  /** what decks go over: a point of the deck, the place, and how much room it needs; for one deck over another the point of the lower */
  private def crossings(land: Array[Double], most: Array[Double]): mutable.ArrayBuffer[(point: Int, under: Int, room: Double)] = {
    val found = mutable.ArrayBuffer.empty[(point: Int, under: Int, room: Double)]
    val index = new PlaceIndex(grounded.values ++ decks.values)(edge => Jts.box(edge.a, edge.b))
    for (edge <- decks.values if !edge.isSteps; below <- index.near(Jts.box(edge.a, edge.b)) if below.layer < edge.layer && below.layer > -9) {
      val share = edge.crossing(below.a, below.b)
      if (!share.isNaN && below.from != edge.from && below.from != edge.to && below.to != edge.from && below.to != edge.to) {
        val at = share * (edge.points.length - 1)
        val under = if (below.points.isEmpty) -1 else {
          val there = below.crossing(edge.a, edge.b)
          below.points(Math.rint((if (there.isNaN) 0.5 else there) * (below.points.length - 1)).toInt)
        }
        val room = (if (below.isRail) 6.0 else if (below.isForCars) 5.0 else 3.0) + DeckPlanner.beam
        // a street for feet makes no hump over what it does not clear even so: heights of the ground are not that sure under an old bridge
        def isInVain(point: Int): Boolean = edge.isForFeet && under < 0 && land(point) + room > most(point)
        for (point <- Vector(edge.points(Math.floor(at).toInt), edge.points(Math.ceil(at).toInt)) if !isInVain(point)) found += ((point, under, room))
      }
    }
    found
  }

  private def needs(crossings: mutable.ArrayBuffer[(point: Int, under: Int, room: Double)], land: Array[Double], y: Array[Double] | Null): Array[Double] = {
    val need = Array.fill(land.length)(Double.NegativeInfinity)
    for (crossing <- crossings) {
      val below = if (crossing.under < 0) land(crossing.point) else if (y == null) land(crossing.under) else y(crossing.under)
      need(crossing.point) = Math.max(need(crossing.point), below + crossing.room)
      // over all of its width, so that rounding takes nothing from the middle
      for (link <- links(crossing.point) if link.length < 10) need(link.to) = Math.max(need(link.to), below + crossing.room)
    }
    for (i <- FastRange(land.length)) {
      val (under, water) = (heights.bed(places(i).x, places(i).z), heights.water(places(i).x, places(i).z))
      val isWide = links(i).forall(_.steepest <= 0.07)
      if (under < water - 1.5) need(i) = Math.max(need(i), water + (if (isWide) 6.0 else 3.0))
    }
    need
  }
}


private object DeckPlanner {
  /** metres: what lies nearer beside each other in one layer lies on one deck */
  private val deckWidth = 16.0
  private val storey = 4.0
  /** metres from the road down to the lower side, and what rounding takes */
  private val beam = 1.2
}
