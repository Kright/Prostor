package me.kright.prostor.region.traffic

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.CellRange
import me.kright.prostor.region.site.{AlongLine, CellSite, Chance}
import me.kright.prostor.region.surface.CellGround
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Makes lanes and turns of the streets of some cells, or of the tracks there, or of the ways of who walks: a builder for each.
 *
 * @param cells    beyond them nobody drives
 * @param sharpest the cosine of the sharpest turn that is taken: -0.93 is all but back, trams go hardly aside
 * @param stopsAtEnds whether one brakes where the net ends, as trains do
 * @param isOnFoot those who walk turn at once, wait for nobody and rather do not go over a carriageway aslant */
final class TrafficNetBuilder(cells: CellRange, heights: RegionHeights, isLeftHand: Boolean, sharpest: Double = -0.93, isOnFoot: Boolean = false, stopsAtEnds: Boolean = false) {
  import TrafficLane.unit
  import TrafficNetBuilder.*

  private val pieces = ArrayBuffer.empty[TrafficPiece]
  private val at = mutable.LongMap.empty[ArrayBuffer[TrafficPiece]]
  private val places = mutable.LongMap.empty[GroundPoint]
  private val lanes = ArrayBuffer.empty[TrafficLane]
  /** nodes where feet cross, or where one waits for a light */
  private val waits = mutable.LongMap.empty[Double]
  /** turns that go on by the outer lane of a ring where one may leave it: few do */
  private val roundAgain = mutable.BitSet.empty
  private val lights = mutable.LongMap.empty[Boolean]
  /** for who walks: main streets, and where one goes over them */
  private val carriageways = new Carriageways
  private val crossed = mutable.HashSet.empty[Long]
  /** by the way of a track: whether they go against how it is drawn */
  private val backward = mutable.LongMap.empty[Boolean]
  /** of nodes in tunnels */
  private val lifted = mutable.LongMap.empty[Double]

  /** what of its streets lies in this cell */
  def add(plan: RegionCell): Unit = {
    for (street <- plan.streets if street.kind == StreetKind.Crossing; node <- street.nodes) waits(node) = zebra
    for (spot <- plan.spots) {
      if (spot.kind == SpotKind.Crossing) waits(spot.id) = zebra
      else if (spot.kind == SpotKind.TrafficLight || spot.kind == SpotKind.StopSign) waits.getOrElseUpdate(spot.id, 0.5)
      if (spot.kind == SpotKind.TrafficLight) lights(spot.id) = true
    }
    plan.streets.filter(isDriven).foreach(street => add(plan, street, StreetLanes.of(street, isLeftHand), CellSite.sunk(street), speedOf(street)))
  }

  /** pavements, paths and squares */
  def addPaths(plan: RegionCell): Unit = {
    plan.streets.foreach(carriageways.add)
    for (street <- plan.streets if street.kind == StreetKind.Crossing) crossed ++= street.nodes
    for (spot <- plan.spots if spot.kind == SpotKind.Crossing || spot.kind == SpotKind.TrafficLight) crossed += spot.id
    for (street <- plan.streets ++ SquarePaths.of(plan) if !street.isTunnel || street.isPassage) {
      val aside = street.width / 2 + GroundPlan.pavementWidth(street) / 2
      val (right, left) = street.kind match {
        case StreetKind.LivingStreet => (Array(street.width / 2 - 1), Array(1 - street.width / 2))
        case kind if kind.isForCars => (if (street.sidewalk.hasRight) Array(aside) else Array.empty[Double], if (street.sidewalk.hasLeft) Array(-aside) else Array.empty[Double])
        case StreetKind.Cycleway | StreetKind.Track => (Array.empty[Double], Array.empty[Double])
        case _ if street.width > 5 => (Array(0.8, street.width / 2 - 1), Array(1 - street.width / 2, -0.8))
        case _ => (Array(street.width / 5), Array(-street.width / 5))
      }
      if (right.length + left.length > 0 && street.access != StreetAccess.Nobody) {
        val path = street.copy(isOneWay = false, surface = StreetSurface.Asphalt)
        add(plan, path, new StreetLanes(standingLeft = 0, standingRight = 0, forward = right, backward = left), sunk = if (street.kind == StreetKind.Crossing) CellGround.kerb else 0, speed = if (street.kind == StreetKind.Steps) 0.7 else 1.3)
      }
    }
  }

  /** the tracks of trams in this cell, each as a street of one lane: of two beside each other they take the one on their side */
  def addTracks(plan: RegionCell): Unit =
    addRails(plan, plan.rails.filter(rail => rail.kind == RailKind.Tram && !rail.isSiding), speed = 9.5)

  /** the main lines of trains; on other tracks they stand: [[StandingTrainPlanner]] */
  def addLines(plans: Iterable[RegionCell]): Unit = {
    // a cell knows of those alone that end in it
    val held = plans.iterator.flatMap(TrackChain.of(_)).filter(_.isHeld).flatMap(_.rails.map(_.id)).toSet
    for (plan <- plans) addRails(plan, plan.rails.filter(rail => TrackChain.isMain(rail) && !held.contains(rail.id)), speed = 19)
  }

  private def addRails(plan: RegionCell, tracks: ArraySeq[Rail], speed: Double): Unit = {
    for (rail <- tracks) {
      val drawn = rail.line.points
      // of a way that goes through many cells the first tells it for all
      val isBack = backward.getOrElseUpdate(rail.id, rail.direction match {
        case LineDirection.Forward => false
        case LineDirection.Backward => true
        case _ => isAgainst(rail, tracks)
      })
      val line = if (isBack) new GroundLine(FlatArray.from(ArraySeq.tabulate(drawn.size)(i => drawn(drawn.size - 1 - i)))) else rail.line
      val street = Street(rail.id, line, if (isBack) rail.nodes.reverse else rail.nodes, StreetKind.Tertiary, width = 2.6, lanes = 1, isOneWay = true, layer = rail.layer, isBridge = rail.isBridge, isTunnel = rail.isTunnel)
      add(plan, street, StreetLanes.ofTrack, sunk = if (rail.isPaved) CellGround.kerb else 0, speed)
    }
  }

  /** most of its neighbours lie on the side where those who come against it have to be, if it is taken as it is drawn */
  private def isAgainst(rail: Rail, tracks: ArraySeq[Rail]): Boolean = {
    var balance = 0
    AlongLine.every(rail.line, from = 1, step = 8) { (_, at, way) =>
      for (other <- tracks if other.id != rail.id) {
        val near = AlongLine.nearest(other.line, at)
        if (near.metres > 2 && near.metres < 6) balance += (if ((near.at - at).x * way.right.x + (near.at - at).z * way.right.z > 0) 1 else -1)
      }
    }
    if (isLeftHand) balance < 0 else balance > 0
  }

  private def add(plan: RegionCell, street: Street, lanes: StreetLanes, sunk: Double, speed: Double): Unit =
    for (i <- 0 until street.line.points.size - 1) {
      val (a, b) = (street.line.points(i), street.line.points(i + 1))
      if (plan.contains((a + b) * 0.5) && cells.contains(RegionCell.at(a)) && cells.contains(RegionCell.at(b)) && street.nodes(i) != street.nodes(i + 1)) {
        val piece = new TrafficPiece(street, street.nodes(i), street.nodes(i + 1), a, b, lanes, sunk, speed,
          deck = if (plan.decks.carries(street) && plan.decks.spanOf(street.nodes(i), street.nodes(i + 1)) != null) plan.decks.line(new GroundLine(FlatArray(a, b)), Array(street.nodes(i), street.nodes(i + 1))) else FlatArray.empty)
        pieces += piece
        places(piece.from) = a
        places(piece.to) = b
        at.getOrElseUpdate(piece.from, ArrayBuffer.empty) += piece
        at.getOrElseUpdate(piece.to, ArrayBuffer.empty) += piece
      }
    }

  def result(): TrafficNet = {
    if (pieces.isEmpty) return TrafficNet.empty
    lift()
    // first from crossings and ends, then what is left are rings
    for (piece <- pieces; node <- Array(piece.from, piece.to) if !piece.isUsed && !isThrough(node)) addRoad(node, piece)
    for (piece <- pieces if !piece.isUsed) addRoad(piece.from, piece)
    val roads = lanes.length
    addTurns()
    freeze(roads)
  }

  private def isThrough(node: Long): Boolean = {
    val here = at(node)
    here.length == 2 && here(0).goesOnIn(here(1)) && !isBarred(node)
  }

  /** feet do not go over here */
  private def isBarred(node: Long): Boolean = isOnFoot && carriageways.reachAt(node) > 0 && !crossed.contains(node)

  /** the heights of tunnels go evenly from mouth to mouth */
  private def lift(): Unit = {
    // in the order of the pieces: what they come to depends on it a little
    val free = pieces.iterator.flatMap(piece => Iterator(piece.from, piece.to)).distinct.filter(node => at(node).forall(_.street.isTunnel)).toArray
    for (node <- free) lifted(node) = ground(places(node))
    for (_ <- 0 until 400; node <- free) {
      var (sum, weights) = (0.0, 0.0)
      for (piece <- at(node)) {
        val weight = 1 / Math.max(piece.length, 0.1)
        sum += weight * heightOf(piece.other(node))
        weights += weight
      }
      lifted(node) = sum / weights
    }
    // it is under what is over it
    for (node <- free) lifted(node) = Math.min(lifted(node), ground(places(node)) - 6)
  }

  private def ground(place: GroundPoint): Double = heights.land(place.x, place.z)

  private def heightOf(node: Long): Double = lifted.getOrElse(node, ground(places(node)))

  /** of the wheels of who drives along these pieces */
  private def heightAt(chain: ArrayBuffer[TrafficPiece], place: GroundPoint): Double = {
    val piece = chain.minBy(_.metresTo(place))
    val height = if (piece.deck.size > 1) piece.deckHeight(place) else if (piece.street.isTunnel) {
      val (from, to) = (heightOf(piece.from), heightOf(piece.to))
      from + (to - from) * place.shareOn(piece.a, piece.b)
    } else ground(place)
    height - piece.sunk
  }

  /** all pieces to the next crossing, as lanes in both directions */
  private def addRoad(from: Long, begin: TrafficPiece): Unit = {
    val chain = ArrayBuffer.empty[TrafficPiece]
    val nodes = ArrayBuffer(from)
    var piece = begin
    var isGoing = true
    while (isGoing) {
      piece.isUsed = true
      chain += piece
      val node = piece.other(nodes.last)
      nodes += node
      if (isThrough(node)) {
        val after = at(node).find(!_.isUsed)
        if (after.isEmpty) isGoing = false else piece = after.get
      } else isGoing = false
    }
    if (chain(0).street.isOneWay && chain(0).from != from) addLanes(chain.reverse, nodes.reverse) else addLanes(chain, nodes)
  }

  private def addLanes(chain: ArrayBuffer[TrafficPiece], nodes: ArrayBuffer[Long]): Unit = {
    val length = chain.iterator.map(_.length).sum
    val road = lanes.length
    val (cutHere, cutThere) = (cut(nodes(0), chain(0), length), cut(nodes.last, chain.last, length))
    val (stopHere, stopThere) = (Math.max(0, stop(nodes, chain) - cutHere), Math.max(0, stop(nodes.reverse, chain.reverse) - cutThere))
    /** metres to the right of the way of the chain */
    def add(offsets: TrafficPiece => Array[Double], isBack: Boolean): Unit = {
      val count = offsets(chain(0)).length
      for (number <- 0 until count) {
        val beside = ArrayBuffer.empty[GroundPoint]
        for (i <- nodes.indices) {
          val ofBefore = if (i > 0) offsets(chain(i - 1))(number) else offsets(chain(0))(number)
          val ofAfter = if (i < chain.length) offsets(chain(i))(number) else ofBefore
          val before = if (i > 0) unit(places(nodes(i)) - places(nodes(i - 1))) else unit(places(nodes(1)) - places(nodes(0)))
          val after = if (i < chain.length) unit(places(nodes(i + 1)) - places(nodes(i))) else before
          val middle = unit(before + after)
          val mitre = Math.max(0.5, middle.x * before.x + middle.z * before.z)
          val offset = (ofBefore + ofAfter) / 2
          /** where a street has another width than the next, the lane goes aside near their joint only */
          def soon(piece: TrafficPiece, own: Double): Unit = {
            val share = 9 / piece.length
            if (Math.abs(own - offset) > 0.1 && share < 0.5) {
              val (here, there) = (places(nodes(i)), places(piece.other(nodes(i))))
              beside += here + (there - here) * share + (if (piece eq chain(Math.min(i, chain.length - 1))) after else before).right * own
            }
          }
          if (i > 0) soon(chain(i - 1), ofBefore)
          beside += places(nodes(i)) + middle.right * (offset / mitre)
          if (i < chain.length) soon(chain(i), ofAfter)
        }
        val made = line(beside, chain, cutHere, cutThere)
        val (points, heights) = if (isBack) (made._1.reverse, made._2.reverse) else made
        // lanes count from the middle of the road
        val fromLeft = if (isBack) count - 1 - number else number
        val inner = if (isLeftHand) count - 1 - fromLeft else fromLeft
        if (points.length > 1 && (!isOnFoot || chain(0).street.kind == StreetKind.Crossing || points.count(carriageways.isOn) <= points.length / 4)) lanes += new TrafficLane(points, heights, chain(0).speed, Math.min(if (isBack) stopHere else stopThere, length * 0.75), road, inner, count, chain(0).street.kind, nodeFrom = if (isBack) nodes.last else nodes(0), nodeTo = if (isBack) nodes(0) else nodes.last,
          isOfRing = chain(0).street.isRoundabout)
      }
    }
    add(piece => if (chainGoesWith(piece, chain, nodes)) piece.lanes.forward else piece.lanes.backward.map(-_).reverse, isBack = false)
    if (!chain(0).street.isOneWay) add(piece => if (chainGoesWith(piece, chain, nodes)) piece.lanes.backward else piece.lanes.forward.map(-_).reverse, isBack = true)
  }

  private def chainGoesWith(piece: TrafficPiece, chain: ArrayBuffer[TrafficPiece], nodes: ArrayBuffer[Long]): Boolean = nodes(chain.indexOf(piece)) == piece.from

  /** corners cut a little, both ends shortened */
  private def line(points: ArrayBuffer[GroundPoint], chain: ArrayBuffer[TrafficPiece], cutHere: Double, cutThere: Double): (Array[GroundPoint], Array[Double]) = {
    val soft = ArrayBuffer(points(0))
    for (i <- 1 until points.length - 1) {
      val (back, on) = (points(i - 1) - points(i), points(i + 1) - points(i))
      val (shareBack, shareOn) = (Math.min(1.0 / 3, 3 / Math.max(back.length, 0.01)), Math.min(1.0 / 3, 3 / Math.max(on.length, 0.01)))
      soft += points(i) + back * shareBack
      soft += points(i) + on * shareOn
    }
    soft += points.last
    val total = (0 until soft.length - 1).iterator.map(i => (soft(i + 1) - soft(i)).length).sum
    val (from, to) = (Math.min(cutHere, total * 0.45), total - Math.min(cutThere, total * 0.45))
    // a point each 8 m at least, for neither the ground nor a deck is even
    val made = ArrayBuffer.empty[GroundPoint]
    var passed = 0.0
    for (i <- 0 until soft.length - 1) {
      val (a, b) = (soft(i), soft(i + 1))
      val length = (b - a).length
      val steps = Math.max(1, Math.ceil(length / 8).toInt)
      for (k <- 0 to steps) {
        val here = passed + length * k / steps
        val share = if (length < 1e-6) 0.0 else (Math.clamp(here, from, to) - passed) / length
        if (share >= -1e-6 && share <= 1 + 1e-6) {
          val place = a + (b - a) * share
          if (made.isEmpty || (made.last - place).length > 0.3) made += place
        }
      }
      passed += length
    }
    (made.toArray, made.iterator.map(heightAt(chain, _)).toArray)
  }

  /** how far before a node a car waits: so that it is not in the way of those who cross */
  private def cut(node: Long, own: TrafficPiece, length: Double): Double = {
    val way = unit(places(own.other(node)) - places(node))
    var far = 0.5
    for (piece <- at(node) if piece ne own) {
      val other = unit(places(piece.other(node)) - places(node))
      val sine = Math.abs(way.x * other.z - way.z * other.x)
      if (sine > 0.35) far = Math.max(far, (if (isOnFoot) piece.lanes.reach else piece.street.width / 2 + 1.6) / sine)
    }
    if (isBarred(node)) far = Math.max(far, carriageways.reachAt(node) + 0.6)
    // a corner is turned within the pavement
    Math.min(if (at(node).length > 2 && !isOnFoot) Math.max(far, 4.0) else far, length * 0.42)
  }

  /** metres from the first node to where one waits who comes to it: `RoadMarks` paints the line there */
  private def stop(nodes: ArrayBuffer[Long], chain: ArrayBuffer[TrafficPiece]): Double = {
    val own = chain(0)
    val way = unit(places(nodes(1)) - places(nodes(0)))
    var far = 0.0
    val here = if (isOnFoot) ArrayBuffer.empty[TrafficPiece] else at(nodes(0))
    if (here.length > 2) for (piece <- here if piece ne own) {
      val other = unit(places(piece.other(nodes(0))) - places(nodes(0)))
      val sine = Math.abs(way.x * other.z - way.z * other.x)
      if (sine > 0.35) far = Math.max(far, (piece.street.width / 2 + own.street.width / 2 * Math.abs(way.x * other.x + way.z * other.z)) / sine + 2.5)
    }
    var along = 0.0
    for (i <- 1 until nodes.length if along < 24) {
      along += chain(i - 1).length
      if (along < 24 && here.length > 2) for (room <- waits.get(nodes(i))) far = Math.max(far, along + room)
    }
    Math.min(far, 26)
  }

  private def speedOf(street: Street): Double = {
    0.95 * (if (street.speedLimit > 2 && street.speedLimit < 40) street.speedLimit else street.kind match {
      case StreetKind.Motorway => 30.0
      case StreetKind.Trunk => 21.0
      case StreetKind.Primary | StreetKind.Secondary | StreetKind.Tertiary => 13.9
      case StreetKind.LivingStreet => 3.5
      case _ => 8.5
    })
  }

  private def addTurns(): Unit = {
    val (from, to) = (mutable.LongMap.empty[ArrayBuffer[Int]], mutable.LongMap.empty[ArrayBuffer[Int]])
    for (i <- lanes.indices) {
      from.getOrElseUpdate(lanes(i).nodeFrom, ArrayBuffer.empty) += i
      to.getOrElseUpdate(lanes(i).nodeTo, ArrayBuffer.empty) += i
    }
    for ((node, arriving) <- to.iterator.toArray.sortBy(_._1); i <- arriving) {
      val lane = lanes(i)
      val leaving = from.getOrElse(node, ArrayBuffer.empty[Int])
      val roads = leaving.groupBy(lanes(_).of).values.toArray.sortBy(_(0))
      val others = roads.filter(road => turnOf(lane, lanes(road(0))) > sharpest && lanes(road(0)).of != lane.of)
      for (road <- others) if (lane.isOfRing || lanes(road(0)).isOfRing) {
        // who goes round comes outwards lane by lane and leaves by the outer ones, who comes takes these or the one beside them
        val (ofRing, into) = (lane.isOfRing, lanes(road(0)).isOfRing)
        val count = road.length
        val aside = if (ofRing && into && count == lane.count) lane.number else lane.number + count - lane.count
        val targets = if (ofRing && into) Array(aside, aside + 1) else if (ofRing || lane.number > 0) Array(aside) else Array(aside, aside - 1)
        val possible = targets.filter(number => number >= 0 && number < count)
        // of a street with more lanes than there are for them
        for (number <- if (possible.isEmpty && !ofRing) Array(0) else possible; to <- road.find(lanes(_).number == number)) addTurn(i, to)
      } else {
        val sine = sineOf(lane, lanes(road(0)))
        val cosine = turnOf(lane, lanes(road(0)))
        val isAcross = cosine < 0.7
        // to the right by the lane at the right, to the left by the one at the left; straight on by each
        val isToOuter = (sine > 0) != isLeftHand
        val isAllowed = lane.count == 1 || !isAcross || others.length == 1 || (if (isToOuter) lane.number == lane.count - 1 else lane.number == 0)
        if (isAllowed) {
          val count = road.length
          val target = if (isAcross) (if (isToOuter) count - 1 else Math.min(lane.number, count - 1)) else if (lane.count == count) lane.number else Math.min(lane.number * count / lane.count + (if (lane.count < count && Chance.of(i.toLong, "side") < 0.5) 1 else 0), count - 1)
          for (into <- road.find(lanes(_).number == target)) addTurn(i, into)
        }
      }
      if (lane.isOfRing && lane.number == lane.count - 1) {
        val (again, out) = lane.next.partition(turn => lanes(lanes(turn).next.head).isOfRing)
        if (out.nonEmpty) roundAgain ++= again
      }
      // back where one came from, at a dead end within the place
      if (others.isEmpty && at(node).length == 1 || isOnFoot && lane.next.isEmpty && isBarred(node)) for (back <- leaving.find(j => lanes(j).of == lane.of)) addTurn(i, back)
    }
  }

  private def turnOf(from: TrafficLane, to: TrafficLane): Double = from.wayOut.x * to.wayIn.x + from.wayOut.z * to.wayIn.z

  /** over 0 to the right */
  private def sineOf(from: TrafficLane, to: TrafficLane): Double = from.wayOut.x * to.wayIn.z - from.wayOut.z * to.wayIn.x

  private def addTurn(from: Int, to: Int): Unit = {
    val (a, b) = (lanes(from), lanes(to))
    if (isOnFoot && isBarred(a.nodeTo) && a.of != b.of && carriageways.isOver(a.end, b.begin)) return

    val (p, q, wayP, wayQ) = (a.end, b.begin, a.wayOut, b.wayIn)
    val far = (q - p).length
    val isBack = turnOf(a, b) < -0.9
    val handle = if (isBack) Math.max(far * 1.1, 5.0) else far * 0.38
    val steps = if (far < 1) 1 else 10
    val points = Array.tabulate(steps + 1) { i =>
      val t = i.toDouble / steps
      val u = 1 - t
      p * (u * u * u) + (p + wayP * handle) * (3 * u * u * t) + (q - wayQ * handle) * (3 * u * t * t) + q * (t * t * t)
    }
    val (yP, yQ) = (a.heights.last, b.heights(0))
    // the tighter, the slower
    val turned = Math.acos(Math.clamp(turnOf(a, b), -1.0, 1.0))
    val radius = far / Math.max(2 * Math.sin(turned / 2), 0.02)
    val speed = Math.min(Math.min(a.speed, b.speed), if (isBack) 2.0 else Math.max(2.2, Math.sqrt(2.2 * radius)))
    a.next = lanes.length :: a.next
    lanes += new TrafficLane(points, Array.tabulate(steps + 1)(i => yP + (yQ - yP) * i / steps), speed, stop = 0, of = -1, number = 0, count = 1, b.kind, nodeFrom = a.nodeTo, nodeTo = a.nodeTo,
      rank = rankOf(a, b), green = greenOf(a))
    lanes.last.next = List(to)
  }

  /** round a ring first, then straight on before who turns over the way of those against it, main streets before lesser ones */
  private def rankOf(a: TrafficLane, b: TrafficLane): Int =
    if (a.isOfRing) (if (b.isOfRing && a.number == b.number) 0 else 1) else if (isWithin(a)) 0 else if (b.isOfRing) Crossings.intoRing else {
      val isOver = turnOf(a, b) < 0.7 && (sineOf(a, b) > 0) == isLeftHand
      2 + 2 * Math.min(a.kind.ordinal, StreetKind.Residential.ordinal) + (if (isOver) 1 else 0)
    }

  /** between two nodes of one crossing with lights: who is there leaves it */
  private def isWithin(lane: TrafficLane): Boolean = lane.length < 30 && lights.contains(lane.nodeFrom) && lights.contains(lane.nodeTo) && at(lane.nodeFrom).length > 2

  /** two streets that cross get it by turns, and so do all that go their way */
  private def greenOf(lane: TrafficLane): Double =
    if (!lights.contains(lane.nodeTo) || at(lane.nodeTo).length < 3 || lane.isOfRing || isWithin(lane)) Double.NaN else {
      val main = at(lane.nodeTo).minBy(piece => (piece.street.kind.ordinal, piece.street.id))
      val (way, own) = (unit(main.b - main.a), lane.wayOut)
      // one quarter of the compass is always the first, so that crossings beside each other are green together
      val isMainFirst = Math.abs(way.x) > Math.abs(way.z)
      val isAlong = Math.abs(own.x * way.x + own.z * way.z) > 0.7
      if (isAlong == isMainFirst) 0 else Crossings.cycle / 2
    }

  private def freeze(roads: Int): TrafficNet = {
    val first = lanes.scanLeft(0)(_ + _.points.length).toArray
    val points = lanes.iterator.flatMap(_.points).toArray
    val along = lanes.iterator.flatMap(lane => lane.points.indices.iterator.scanLeft(0.0)((sum, i) => if (i == 0) 0 else sum + (lane.points(i) - lane.points(i - 1)).length).drop(1)).toArray
    val turnsAt = (roads until lanes.length).groupBy(lanes(_).nodeFrom)
    val foes = Array.tabulate(lanes.length)(i => if (i < roads || isOnFoot) Array.empty[Int] else turnsAt(lanes(i).nodeFrom).filter(j => areFoes(lanes(i), lanes(j))).toArray)
    new TrafficNet(first, points.map(_.x), lanes.iterator.flatMap(_.heights).toArray, points.map(_.z), along, speeds(first, along, roads),
      nextFirst = lanes.scanLeft(0)(_ + _.next.length).toArray, next = lanes.iterator.flatMap(_.next).toArray, isTurn = Array.tabulate(lanes.length)(_ >= roads), stop = lanes.iterator.map(_.stop).toArray,
      foeFirst = foes.scanLeft(0)(_ + _.length), foes = foes.flatten,
      rank = lanes.iterator.map(_.rank).toArray, green = lanes.iterator.map(_.green).toArray,
      weight = Array.tabulate(lanes.length)(i => if (i < roads) lanes(i).length * busyOf(lanes(i).kind) else 0.0),
      choice = lanes.iterator.zipWithIndex.map((lane, i) => if (i < roads) 0.0 else (if (isOnFoot) 1 / (1 + lane.length * lane.length / 25) else if (roundAgain(i)) 0.25 else 1) * Math.sqrt(busyOf(lane.kind)) * (0.35 + Math.max(0.0, lane.wayIn.x * lane.wayOut.x + lane.wayIn.z * lane.wayOut.z))).toArray)
  }

  private def busyOf(kind: StreetKind): Double = if (isOnFoot) walkers(kind) else busy(kind)

  /** they come nearer to each other than two cars may */
  private def areFoes(a: TrafficLane, b: TrafficLane): Boolean =
    (a ne b) && a.begin != b.begin && a.points.exists(p => b.points.exists(q => (p - q).length < 2.1))

  private def speeds(first: Array[Int], along: Array[Double], roads: Int): Array[Double] = {
    val most = lanes.iterator.flatMap { lane =>
      lane.points.indices.iterator.map { i =>
        if (lane.of < 0 || i == 0 || i == lane.points.length - 1) lane.speed else {
          val (in, out) = (lane.points(i) - lane.points(i - 1), lane.points(i + 1) - lane.points(i))
          val bend = Math.abs(in.x * out.z - in.z * out.x) / Math.max(in.length * out.length, 1e-6) / Math.max((in.length + out.length) / 2, 1)
          Math.min(Math.max(Math.sqrt(2.2 / Math.max(bend, 1e-4)), 2.5), lane.speed)
        }
      }
    }.toArray
    def brakeAlong(way: Int): Unit =
      for (i <- first(way + 1) - 2 to first(way) by -1) most(i) = Math.min(most(i), Math.sqrt(most(i + 1) * most(i + 1) + 2 * TrafficNet.braking * (along(i + 1) - along(i))))
    for (way <- roads until lanes.length) brakeAlong(way)
    for (way <- 0 until roads) {
      val last = first(way + 1) - 1
      if (lanes(way).next.nonEmpty) most(last) = Math.min(most(last), lanes(way).next.map(turn => most(first(turn))).max)
      else if (stopsAtEnds) most(last) = 0
      brakeAlong(way)
    }
    most
  }
}


private object TrafficNetBuilder {
  /** metres from the middle of a zebra to who waits */
  private inline val zebra = 2.6

  private def isDriven(street: Street): Boolean = street.kind.isForCars && street.kind != StreetKind.Service && street.access == StreetAccess.Everybody

  /** people on a metre, by each other */
  private def walkers(kind: StreetKind): Double = kind match {
    case StreetKind.Pedestrian => 1.6
    case StreetKind.LivingStreet => 0.9
    case StreetKind.Primary | StreetKind.Secondary | StreetKind.Tertiary => 0.8
    case StreetKind.Steps | StreetKind.Footway | StreetKind.Sidewalk | StreetKind.Crossing | StreetKind.Residential => 0.5
    case StreetKind.Service => 0.2
    case _ => 0.15
  }

  /** cars on a metre of a lane, by each other */
  private def busy(kind: StreetKind): Double = kind match {
    case StreetKind.Motorway => 2.0
    case StreetKind.Trunk | StreetKind.Primary => 1.6
    case StreetKind.Secondary => 1.2
    case StreetKind.Tertiary => 0.8
    case StreetKind.LivingStreet => 0.05
    case _ => 0.18
  }
}
