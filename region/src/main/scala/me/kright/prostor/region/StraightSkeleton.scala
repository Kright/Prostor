package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** The roof of one slope over any outline: its edges go inwards side by side, a corner on its way draws a hip, a valley or a ridge, and what an edge sweeps is the face over it.
 *
 * All corners are moved by a millimetre at random, so no two things happen at once and parallel edges meet somewhere: there are no special cases. The result is then looked at as a whole, and what does not fill the outline is tried anew. */
object StraightSkeleton {
  /** @param rings  the outline and its holes, as [[GroundShape]] has them, no three neighbours in a line
   *  @param stages one after another
   *  @return null if no try has filled the outline */
  def faces(rings: ArraySeq[FlatArray[GroundPoint]], stages: ArraySeq[SkeletonStage] = ArraySeq(SkeletonStage.whole)): ArraySeq[SkeletonFace] | Null = {
    val area = rings.map(GroundShape.signedArea).sum
    var attempt = 0
    while (attempt < 4) {
      val made = new Wavefront(rings, seed = attempt, jitter = 0.001 * (1 << attempt)).run(stages)
      if (made != null && isWhole(made, area, isToTheEnd = stages.last.until.isInfinite)) return made
      attempt += 1
    }
    null
  }

  private def isWhole(faces: ArraySeq[SkeletonFace], area: Double, isToTheEnd: Boolean): Boolean = {
    val error = 0.02 + 0.004 * area
    val areas = faces.map(_.area)
    areas.forall(_ > -error) && areas.sum < area + error && (!isToTheEnd || areas.sum > area - error)
  }
}


/** A corner of the front on its way, between the edge that comes to it and the one that goes from it. The front goes counterclockwise in x and `up`, which is -z. */
private final class FrontCorner(val before: Int, val after: Int, val node: Int, val x: Double, val up: Double, val since: Double, val speedX: Double, val speedUp: Double, val isReflex: Boolean) {
  var previous: FrontCorner = scala.compiletime.uninitialized
  var next: FrontCorner = scala.compiletime.uninitialized
  var isGone = false

  def xAt(way: Double): Double = x + speedX * (way - since)

  def upAt(way: Double): Double = up + speedUp * (way - since)
}


private final class Wavefront(rings: ArraySeq[FlatArray[GroundPoint]], seed: Int, jitter: Double) {
  private val random = new java.util.SplittableRandom(seed)
  private val nodeX, nodeUp, nodeWay = ArrayBuffer[Double]()

  // an edge of the front: what it is of, its direction, and the line it stands on when nothing has gone: the inner normal is (-dirUp, dirX)
  private val edgeOf = ArrayBuffer[Int]()
  private val dirX, dirUp, offset, speed = ArrayBuffer[Double]()
  private val base = ArrayBuffer[(Int, Int)]()
  private val arcs = ArrayBuffer[ArrayBuffer[(Int, Int)]]()

  private var corners = ArrayBuffer[FrontCorner]()
  private var way = 0.0
  private var hasFailed = false

  def run(stages: ArraySeq[SkeletonStage]): ArraySeq[SkeletonFace] | Null = {
    val made = ArraySeq.newBuilder[SkeletonFace]
    var fronts = {
      var first = 0
      rings.map { ring =>
        val front = ArraySeq.tabulate(ring.size) { i =>
          val point = ring(i)
          (node = node(point.x + random.nextDouble(-jitter, jitter), -point.z + random.nextDouble(-jitter, jitter), 0), edge = first + i)
        }
        first += ring.size
        front
      }
    }
    val firstNodes = nodeX.length
    for (stage <- stages.indices if !hasFailed && fronts.nonEmpty) {
      begin(fronts, stages(stage))
      sweep(stages(stage).until)
      if (!hasFailed) {
        fronts = if (corners.isEmpty) ArraySeq.empty else end()
        for (edge <- base.indices) {
          val face = faceOf(edge, stage)
          if (face == null) hasFailed = true else made += face
        }
      }
    }
    if (hasFailed) return null
    // the corners of the outline are where they were
    val exact = rings.flatMap(ring => ArraySeq.tabulate(ring.size)(ring(_)))
    require(exact.length == firstNodes)
    made.result().map { face =>
      val placed = FlatArray[GroundPoint](face.corners.size)
      for (i <- FastRange(placed.size)) {
        val number = face.corners(i).x.toInt
        placed(i) = if (number < firstNodes) exact(number) else GroundPoint(nodeX(number), -nodeUp(number))
      }
      new SkeletonFace(face.edge, face.stage, placed, face.ways)
    }
  }

  private def node(x: Double, up: Double, way: Double): Int = {
    nodeX += x
    nodeUp += up
    nodeWay += way
    nodeX.length - 1
  }

  private def begin(fronts: ArraySeq[ArraySeq[(node: Int, edge: Int)]], stage: SkeletonStage): Unit = {
    for (list <- Vector(dirX, dirUp, offset, speed)) list.clear()
    edgeOf.clear()
    base.clear()
    arcs.clear()
    corners.clear()
    for (front <- fronts) {
      val first = edgeOf.length
      for (i <- front.indices) {
        val (from, to) = (front(i).node, front((i + 1) % front.length).node)
        val (x, up) = (nodeX(to) - nodeX(from), nodeUp(to) - nodeUp(from))
        val length = Math.max(Math.hypot(x, up), 1e-12)
        edgeOf += front(i).edge
        dirX += x / length
        dirUp += up / length
        speed += stage.speed(front(i).edge)
        offset += (-up * nodeX(from) + x * nodeUp(from)) / length - speed.last * way
        base += ((from, to))
        arcs += ArrayBuffer()
      }
      val made = front.indices.map(i => corner(first + (i + front.length - 1) % front.length, first + i, front(i).node))
      for (i <- made.indices) {
        link(made(i), made((i + 1) % made.length))
        corners += made(i)
      }
    }
  }

  private def link(from: FrontCorner, to: FrontCorner): Unit = {
    from.next = to
    to.previous = from
  }

  private def corner(before: Int, after: Int, node: Int): FrontCorner = {
    val turn = dirX(before) * dirUp(after) - dirUp(before) * dirX(after)
    val same = dirX(before) * dirX(after) + dirUp(before) * dirUp(after)
    var (speedX, speedUp) = (0.0, 0.0)
    if (Math.abs(turn) < 1e-9) {
      // in one line, or a fold without an end, which is a failure if the front has to go on from there
      speedX = if (same < 0) Double.NaN else -dirUp(after) * speed(after)
      speedUp = dirX(after) * speed(after)
    } else {
      speedX = (speed(before) * dirX(after) - speed(after) * dirX(before)) / turn
      speedUp = (speed(before) * dirUp(after) - speed(after) * dirUp(before)) / turn
    }
    new FrontCorner(before, after, node, nodeX(node), nodeUp(node), nodeWay(node), speedX, speedUp, isReflex = turn < 0)
  }

  /** from event to event */
  private def sweep(until: Double): Unit = {
    var steps = 0
    val mostSteps = 20 * corners.length + 100
    while (corners.nonEmpty && !hasFailed) {
      steps += 1
      if (steps > mostSteps) hasFailed = true
      var at = Double.PositiveInfinity
      var who: FrontCorner | Null = null
      var hit: FrontCorner | Null = null
      var i = 0
      while (i < corners.length) {
        val corner = corners(i)
        val closing = closes(corner)
        if (closing < at) {
          at = closing
          who = corner
          hit = null
        }
        if (corner.isReflex) {
          var k = 0
          while (k < corners.length) {
            val other = corners(k)
            if ((other ne corner) && (other.next ne corner) && (other ne corner.next) && (other.next ne corner.previous)) {
              val meeting = meets(corner, other, at)
              if (meeting < at) {
                at = meeting
                who = corner
                hit = other
              }
            }
            k += 1
          }
        }
        i += 1
      }
      if (at >= until) {
        way = until
        return
      }
      if (who == null) hasFailed = true else {
        way = Math.max(way, at)
        if (hit == null) close(who) else split(who, hit)
      }
    }
  }

  /** when the edge after a corner has no length left */
  private def closes(corner: FrontCorner): Double = {
    val (next, edge) = (corner.next, corner.after)
    val length = (next.xAt(way) - corner.xAt(way)) * dirX(edge) + (next.upAt(way) - corner.upAt(way)) * dirUp(edge)
    val growth = (next.speedX - corner.speedX) * dirX(edge) + (next.speedUp - corner.speedUp) * dirUp(edge)
    if (growth >= 0) (if (length < -1e-6) way else Double.PositiveInfinity) else way + Math.max(length / -growth, 0)
  }

  /** when a corner that looks inwards runs into the edge after `from`, if it does before `latest` */
  private def meets(corner: FrontCorner, from: FrontCorner, latest: Double): Double = {
    val edge = from.after
    val far = -dirUp(edge) * corner.xAt(way) + dirX(edge) * corner.upAt(way) - offset(edge) - speed(edge) * way
    val growth = -dirUp(edge) * corner.speedX + dirX(edge) * corner.speedUp - speed(edge)
    if (growth >= -1e-12 || far < -1e-6) return Double.PositiveInfinity
    val at = way + Math.max(far, 0) / -growth
    if (at >= latest) return Double.PositiveInfinity
    val (x, up) = (corner.xAt(at), corner.upAt(at))
    val afterFrom = (x - from.xAt(at)) * dirX(edge) + (up - from.upAt(at)) * dirUp(edge)
    val beforeTo = (from.next.xAt(at) - x) * dirX(edge) + (from.next.upAt(at) - up) * dirUp(edge)
    if (afterFrom >= -1e-7 && beforeTo >= -1e-7) at else Double.PositiveInfinity
  }

  private def leave(corner: FrontCorner, at: Int): Unit = {
    if (corner.node != at) {
      arcs(corner.before) += ((corner.node, at))
      arcs(corner.after) += ((corner.node, at))
    }
    corner.isGone = true
  }

  private def close(corner: FrontCorner): Unit = {
    val next = corner.next
    val at = node((corner.xAt(way) + next.xAt(way)) / 2, (corner.upAt(way) + next.upAt(way)) / 2, way)
    leave(corner, at)
    leave(next, at)
    val made = this.corner(corner.before, next.after, at)
    link(corner.previous, made)
    link(made, next.next)
    settle(made)
    corners.filterInPlace(!_.isGone)
  }

  private def split(corner: FrontCorner, from: FrontCorner): Unit = {
    val at = node(corner.xAt(way), corner.upAt(way), way)
    leave(corner, at)
    val to = from.next
    val (one, two) = (this.corner(corner.before, from.after, at), this.corner(from.after, corner.after, at))
    link(corner.previous, one)
    link(two, corner.next)
    link(one, to)
    link(from, two)
    settle(one)
    settle(two)
    corners.filterInPlace(!_.isGone)
  }

  /** a new corner stays, unless there is no ground left within its front */
  private def settle(made: FrontCorner): Unit = {
    if (made.next.next eq made) {
      leave(made.next, made.node)
      made.isGone = true
    } else if (!made.isGone) {
      if (made.speedX.isNaN) hasFailed = true
      corners += made
    }
  }

  /** the front where the stage ends, for the next one */
  private def end(): ArraySeq[ArraySeq[(node: Int, edge: Int)]] = {
    val nodes = java.util.IdentityHashMap[FrontCorner, Integer]()
    for (corner <- corners) nodes.put(corner, node(corner.xAt(way), corner.upAt(way), way))
    def nodeOf(corner: FrontCorner): Int = nodes.get(corner).nn.intValue
    for (corner <- corners) {
      val at = nodeOf(corner)
      arcs(corner.before) += ((corner.node, at))
      arcs(corner.after) += ((corner.node, at))
      arcs(corner.after) += ((at, nodeOf(corner.next)))
    }
    val fronts = ArraySeq.newBuilder[ArraySeq[(node: Int, edge: Int)]]
    val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap[FrontCorner, java.lang.Boolean]()).nn
    for (corner <- corners if !seen.contains(corner)) {
      val front = ArraySeq.newBuilder[(node: Int, edge: Int)]
      var at = corner
      while (seen.add(at)) {
        front += ((node = nodeOf(at), edge = edgeOf(at.after)))
        at = at.next
      }
      fronts += front.result()
    }
    fronts.result()
  }

  /** its corners are numbers of nodes in x, for the time being; null if its border is no ring */
  private def faceOf(edge: Int, stage: Int): SkeletonFace | Null = {
    val (from, to) = base(edge)
    val left = arcs(edge)
    val ring = ArrayBuffer(from, to)
    while (ring.last != from) {
      val at = ring.last
      val found = left.indexWhere(arc => arc._1 == at || arc._2 == at)
      if (found < 0) return null
      val arc = left.remove(found)
      ring += (if (arc._1 == at) arc._2 else arc._1)
    }
    ring.dropRightInPlace(1)
    if (left.nonEmpty) return null
    if (ring.length < 3) return new SkeletonFace(edgeOf(edge), stage, FlatArray(GroundPoint(from, 0), GroundPoint(to, 0), GroundPoint(to, 0)), Array(nodeWay(from), nodeWay(to), nodeWay(to)))
    val corners = FlatArray[GroundPoint](ring.length)
    for (i <- FastRange(ring.length)) corners(i) = GroundPoint(ring(i), 0)
    new SkeletonFace(edgeOf(edge), stage, corners, ring.map(nodeWay(_)).toArray)
  }
}
