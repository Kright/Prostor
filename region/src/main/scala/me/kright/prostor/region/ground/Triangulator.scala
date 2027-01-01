package me.kright.prostor.region.ground

import me.kright.gametools.mathutil.FastRange

import scala.collection.mutable

/** A square cut into triangles through given points and along given lines, by Delaunay where no line says otherwise.
 *
 * Places are whole numbers, at most 2²⁰, so on which side of a line a point lies is exact. A half-edge `e` belongs to the triangle `e / 3` and goes from `corners(e)` to that of [[next]];
 * the triangle lies where `x × z` turns positive, which is clockwise as seen from above.
 *
 * @param side of the square from 0, 0 */
private[region] final class Triangulator(side: Int, expected: Int) {
  private var xs, zs = new Array[Double](expected + 4)
  private var pointCount = 0
  var corners: Array[Int] = new Array(6 * expected + 24)
  /** the half-edge on the other side, -1 at the border of the square */
  var twins: Array[Int] = new Array(6 * expected + 24)
  /** along a line */
  var fixed: Array[Boolean] = new Array(6 * expected + 24)
  private var halfEdges = 0
  /** one half-edge that begins at a point */
  private var starts = new Array[Int](expected + 4)
  private val numbers = mutable.LongMap.empty[Int]
  private var last = 0
  private var stack = new Array[Int](256)
  /** lines that crossed others, which should not be: they are not whole */
  var broken = 0

  begin()

  def points: Int = pointCount

  def triangles: Int = halfEdges / 3

  def x(point: Int): Double = xs(point)

  def z(point: Int): Double = zs(point)

  /** the number of a point; one that is there already is not added again */
  def add(px: Int, pz: Int): Int = {
    require(px >= 0 && pz >= 0 && px <= side && pz <= side, s"$px, $pz in a square of $side")
    val key = px.toLong << 32 | pz
    val known = numbers.getOrElse(key, -1)
    if (known >= 0) return known
    val point = newPoint(px, pz)
    val e = locate(px, pz)
    if (onEdge(e, point)) split(e, point)
    else if (onEdge(next(e), point)) split(next(e), point)
    else if (onEdge(before(e), point)) split(before(e), point)
    else divide(e / 3, point)
    point
  }

  /** a line from one point to another; through points that lie on it */
  def fix(from: Int, to: Int): Unit = {
    var a = from
    var turns = 0
    while (a != to && turns < 10000) {
      a = fixOne(a, to)
      turns += 1
    }
  }

  def next(e: Int): Int = if (e % 3 == 2) e - 2 else e + 1

  def before(e: Int): Int = if (e % 3 == 0) e + 2 else e - 1

  private def begin(): Unit = {
    for ((x, z) <- Vector((0, 0), (side, 0), (side, side), (0, side))) newPoint(x, z)
    put(0, 0)
    put(1, 1)
    put(2, 2)
    put(3, 0)
    put(4, 2)
    put(5, 3)
    halfEdges = 6
    for (e <- FastRange(6)) twins(e) = -1
    link(2, 3)
  }

  private def newPoint(px: Int, pz: Int): Int = {
    if (pointCount == xs.length) {
      xs = java.util.Arrays.copyOf(xs, pointCount * 2).nn
      zs = java.util.Arrays.copyOf(zs, pointCount * 2).nn
      starts = java.util.Arrays.copyOf(starts, pointCount * 2).nn
    }
    xs(pointCount) = px
    zs(pointCount) = pz
    numbers(px.toLong << 32 | pz) = pointCount
    pointCount += 1
    pointCount - 1
  }

  private def newTriangle(): Int = {
    if (halfEdges + 3 > corners.length) {
      corners = java.util.Arrays.copyOf(corners, halfEdges * 2).nn
      twins = java.util.Arrays.copyOf(twins, halfEdges * 2).nn
      fixed = java.util.Arrays.copyOf(fixed, halfEdges * 2).nn
    }
    halfEdges += 3
    halfEdges - 3
  }

  private def put(e: Int, point: Int): Unit = {
    corners(e) = point
    starts(point) = e
  }

  private def link(a: Int, b: Int): Unit = {
    twins(a) = b
    if (b >= 0) twins(b) = a
  }

  /** twice the area; more than 0 if c lies on the side of a triangle at a → b */
  private def turn(a: Int, b: Int, c: Int): Double = (xs(b) - xs(a)) * (zs(c) - zs(a)) - (zs(b) - zs(a)) * (xs(c) - xs(a))

  private def onEdge(e: Int, point: Int): Boolean = turn(corners(e), corners(next(e)), point) == 0

  /** a half-edge of a triangle that has the place, on its border perhaps */
  private def locate(px: Double, pz: Double): Int = {
    def isOut(e: Int): Boolean = {
      val (a, b) = (corners(e), corners(next(e)))
      (xs(b) - xs(a)) * (pz - zs(a)) - (zs(b) - zs(a)) * (px - xs(a)) < 0
    }
    var e = last
    var steps = 0
    while (steps < halfEdges) {
      // begins at another edge each time, or it could go round for ever
      val first = e - e % 3 + steps % 3
      val out = if (isOut(first)) first else if (isOut(next(first))) next(first) else if (isOut(before(first))) before(first) else -1
      if (out < 0) {
        last = e
        return e
      }
      e = twins(out)
      steps += 1
    }
    throw new IllegalStateException(s"no triangle at $px, $pz")
  }

  private def divide(triangle: Int, point: Int): Unit = {
    val e = triangle * 3
    val (a, b, c) = (corners(e), corners(e + 1), corners(e + 2))
    val (ofB, ofC) = (twins(e + 1), twins(e + 2))
    val (isBFixed, isCFixed) = (fixed(e + 1), fixed(e + 2))
    val f = newTriangle()
    val g = newTriangle()
    put(e, a); put(e + 1, b); put(e + 2, point)
    put(f, b); put(f + 1, c); put(f + 2, point)
    put(g, c); put(g + 1, a); put(g + 2, point)
    link(f, ofB); link(g, ofC)
    link(e + 1, f + 2); link(f + 1, g + 2); link(g + 1, e + 2)
    fixed(e + 1) = false; fixed(e + 2) = false
    fixed(f) = isBFixed; fixed(f + 1) = false; fixed(f + 2) = false
    fixed(g) = isCFixed; fixed(g + 1) = false; fixed(g + 2) = false
    legalize(e); legalize(f); legalize(g)
  }

  /** an edge at a point on it */
  private def split(e: Int, point: Int): Unit = {
    val twin = twins(e)
    val isFixed = fixed(e)
    val near = halve(e, point)
    val far = if (twin >= 0) halve(twin, point) else -1
    // of each half the piece from its beginning keeps its number, the piece from the point on is the new one
    link(e, far)
    if (twin >= 0) link(near, twin)
    else twins(near) = -1
    for (piece <- Array(e, near, twin, far) if piece >= 0) fixed(piece) = isFixed
    legalize(next(e)); legalize(before(e)); legalize(next(near)); legalize(before(near))
    if (twin >= 0) {
      legalize(next(twin)); legalize(before(twin)); legalize(next(far)); legalize(before(far))
    }
  }

  /** @return the new half-edge from the point to the end of `e` */
  private def halve(e: Int, point: Int): Int = {
    val (en, ep) = (next(e), before(e))
    val (b, c) = (corners(en), corners(ep))
    val (ofN, isNFixed) = (twins(en), fixed(en))
    val f = newTriangle()
    put(f, point); put(f + 1, b); put(f + 2, c)
    put(en, point)
    starts(c) = ep
    link(f + 1, ofN)
    fixed(f + 1) = isNFixed
    link(en, f + 2)
    fixed(en) = false; fixed(f + 2) = false; fixed(f) = false
    f
  }

  /** The edge between two triangles goes to their other corners. */
  private def flip(a: Int): Unit = {
    val b = twins(a)
    val (al, ar, br, bl) = (next(a), before(a), next(b), before(b))
    val (p0, pr, pl, p1) = (corners(ar), corners(a), corners(al), corners(bl))
    val (ofBl, ofAr) = (twins(bl), twins(ar))
    val (isBlFixed, isArFixed) = (fixed(bl), fixed(ar))
    put(a, p1); put(b, p0)
    starts(pr) = br
    starts(pl) = al
    link(a, ofBl); link(b, ofAr); link(ar, bl)
    fixed(a) = isBlFixed; fixed(b) = isArFixed; fixed(ar) = false; fixed(bl) = false
  }

  private def legalize(first: Int): Unit = {
    var depth = 0
    def push(e: Int): Unit = {
      if (depth == stack.length) stack = java.util.Arrays.copyOf(stack, depth * 2).nn
      stack(depth) = e
      depth += 1
    }
    push(first)
    var flips = 0
    while (depth > 0) {
      depth -= 1
      val a = stack(depth)
      val b = twins(a)
      if (b >= 0 && !fixed(a) && isFlipBetter(a, b) && flips < 100000) {
        val (al, ar, br, bl) = (next(a), before(a), next(b), before(b))
        flip(a)
        flips += 1
        push(a); push(al); push(b); push(br)
      }
    }
  }

  /** the far corner lies within the circle of the triangle, by more than doubles may err, or it could flip to and fro */
  private def isFlipBetter(a: Int, b: Int): Boolean = {
    val (p, q, r, s) = (corners(a), corners(next(a)), corners(before(a)), corners(before(b)))
    val (px, pz) = (xs(p) - xs(s), zs(p) - zs(s))
    val (qx, qz) = (xs(q) - xs(s), zs(q) - zs(s))
    val (rx, rz) = (xs(r) - xs(s), zs(r) - zs(s))
    val (pp, qq, rr) = (px * px + pz * pz, qx * qx + qz * qz, rx * rx + rz * rz)
    val sum = pp * (qx * rz - qz * rx) - qq * (px * rz - pz * rx) + rr * (px * qz - pz * qx)
    val size = pp * (Math.abs(qx * rz) + Math.abs(qz * rx)) + qq * (Math.abs(px * rz) + Math.abs(pz * rx)) + rr * (Math.abs(px * qz) + Math.abs(pz * qx))
    sum > size * 1e-13
  }

  /** @return the point up to which the line is there now */
  private def fixOne(from: Int, to: Int): Int = {
    // the triangle at `from` through which the line leaves
    val first = starts(from)
    var e = first
    var isBack = false
    while (true) {
      val (v1, v2) = (corners(next(e)), corners(before(e)))
      val (s1, s2) = (turn(from, to, v1), turn(from, to, v2))
      if (v1 == to || s1 == 0 && isAhead(from, to, v1)) return mark(e, v1)
      if (v2 == to || s2 == 0 && isAhead(from, to, v2)) return mark(before(e), v2)
      if (s1 < 0 && s2 > 0) return cross(from, to, next(e))
      if (!isBack) {
        val around = twins(before(e))
        if (around == first) return giveUp(to)
        if (around < 0) {
          isBack = true
          if (twins(first) < 0) return giveUp(to)
          e = next(twins(first))
        } else e = around
      } else {
        if (twins(e) < 0) return giveUp(to)
        e = next(twins(e))
      }
    }
    to
  }

  private def giveUp(to: Int): Int = {
    broken += 1
    to
  }

  private def isAhead(from: Int, to: Int, point: Int): Boolean = (xs(to) - xs(from)) * (xs(point) - xs(from)) + (zs(to) - zs(from)) * (zs(point) - zs(from)) > 0

  private def mark(e: Int, end: Int): Int = {
    fixed(e) = true
    if (twins(e) >= 0) fixed(twins(e)) = true
    end
  }

  /** flips away what crosses the line, whose first edge is `e`, up to the first point on the line */
  private def cross(from: Int, to: Int, e: Int): Int = {
    val crossed = mutable.ArrayDeque.empty[(Int, Int)]
    var at = e
    var end = -1
    while (end < 0) {
      if (fixed(at)) broken += 1
      crossed += ((corners(at), corners(next(at))))
      val twin = twins(at)
      if (twin < 0) return giveUp(to)
      val far = corners(before(twin))
      val s = turn(from, to, far)
      if (far == to || s == 0) end = far
      else at = if (s > 0) next(twin) else before(twin)
    }
    val made = mutable.ArrayBuffer.empty[(Int, Int)]
    var turns = 0
    while (crossed.nonEmpty && turns < 100000) {
      turns += 1
      val (u, v) = crossed.removeHead()
      val a = edge(u, v)
      if (a >= 0) {
        val (p0, p1) = (corners(before(a)), corners(before(twins(a))))
        if (turn(p0, p1, u) * turn(p0, p1, v) < 0) {
          flip(a)
          if (turn(from, end, p0) * turn(from, end, p1) < 0) crossed += ((p0, p1)) else made += ((p0, p1))
        } else crossed += ((u, v))
      }
    }
    val line = edge(from, end)
    if (line < 0) return giveUp(to)
    mark(line, end)
    for ((u, v) <- made if !(u == from && v == end || u == end && v == from)) {
      val a = edge(u, v)
      if (a >= 0) legalize(a)
    }
    end
  }

  /** the half-edge from one point to another, or that back, -1 for none */
  private def edge(u: Int, v: Int): Int = {
    val first = starts(u)
    var e = first
    while (e >= 0) {
      if (corners(next(e)) == v) return e
      if (corners(before(e)) == v) return before(e)
      e = twins(before(e))
      if (e == first) return -1
    }
    e = twins(first)
    while (e >= 0) {
      e = next(e)
      if (corners(next(e)) == v) return e
      e = twins(e)
    }
    -1
  }
}
