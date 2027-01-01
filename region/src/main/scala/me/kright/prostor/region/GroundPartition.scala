package me.kright.prostor.region

import me.kright.gametools.flatarray.{FlatArray, FlatBuffer}
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.ground.Triangulator
import org.locationtech.jts.geom.{Coordinate, PrecisionModel}
import org.locationtech.jts.noding.snapround.SnapRoundingNoder
import org.locationtech.jts.noding.{NodedSegmentString, SegmentString}

import java.util.ArrayList
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.jdk.CollectionConverters.*

/** The ground of a cell cut into triangles along whatever borders lie on it, so that no two pieces overlap, none is missing, and neighbours have their vertices in common.
 *
 * Borders may cross, touch, lie on one another and be broken: they are put on a grid of 1/64 m together, by which slivers thinner than that go away. What a piece is, is not known here:
 * who gave the borders asks what lies at its [[samples]].
 *
 * @param points    all within the cell or on its border
 * @param corners   three for each triangle, counterclockwise as seen from above
 * @param across    for each corner the corner in the triangle beside, with which the edge from here to the next corner begins there; -1 at the border of the cell
 * @param regions   for each triangle the number of its piece; from one to another only over a border
 * @param samples   a place well within each piece
 * @param sizes     of each piece, m²
 * @param broken    lines that could not be laid whole */
final class GroundPartition(val points: FlatArray[GroundPoint], val corners: Array[Int], val across: Array[Int], val regions: Array[Int], val samples: FlatArray[GroundPoint], val sizes: Array[Double], val broken: Int) {
  def triangles: Int = regions.length

  /** of the triangle of a corner, the corner after it */
  def next(corner: Int): Int = if (corner % 3 == 2) corner - 2 else corner + 1
}


object GroundPartition {
  /** steps in a metre */
  val steps: Double = 64

  /** @param borders lines and rings, the first point of a ring again at its end; what lies out of the cell is cut away
   * @param spots   more vertices, for instance where the ground bends; those on the border of the cell are left out
   * @param isBent  whether the ground between two places is so bent that a border from one to the other wants a vertex in the middle */
  def of(square: WorldCell, borders: IterableOnce[FlatArray[GroundPoint]], spots: IterableOnce[GroundPoint] = ArraySeq.empty, isBent: (GroundPoint, GroundPoint) => Boolean = (_, _) => false): GroundPartition =
    new PartitionMaker(square, isBent).make(borders, spots)
}


private final class PartitionMaker(square: WorldCell, isBent: (GroundPoint, GroundPoint) => Boolean) {
  import GroundPartition.steps

  private val side = Math.round(square.side * steps).toInt
  private val strings = new ArrayList[SegmentString]()
  private var pointCount = 0

  def make(borders: IterableOnce[FlatArray[GroundPoint]], spots: IterableOnce[GroundPoint]): GroundPartition = {
    for (edge <- Vector((square.west, square.north, square.east, square.north), (square.east, square.north, square.east, square.south), (square.west, square.south, square.east, square.south), (square.west, square.north, square.west, square.south)))
      cut(FlatArray(GroundPoint(edge(0), edge(1)), GroundPoint(edge(2), edge(3))), isEdge = true)
    borders.iterator.foreach(cut(_, isEdge = false))
    val noded: Iterable[SegmentString] = try {
      val noder = new SnapRoundingNoder(new PrecisionModel(1))
      noder.computeNodes(strings)
      noder.getNodedSubstrings.nn.asScala.map(_.asInstanceOf[SegmentString])
    } catch {
      // the lines as they are: the triangulator does what can be done
      case _: RuntimeException => strings.asScala
    }
    val lines = noded.toArray
    val net = new Triangulator(side, pointCount + 1000)
    val firsts = new Array[Array[Int]](lines.length)
    val order = Array.tabulate(lines.length)(identity).sortBy { i =>
      val at = lines(i).getCoordinate(0).nn
      PartitionMaker.alongCurve((at.x / side * 1023).toInt, (at.y / side * 1023).toInt)
    }
    for (i <- order) firsts(i) = Array.tabulate(lines(i).size) { k =>
      val at = lines(i).getCoordinate(k).nn
      net.add(onGrid(at.x), onGrid(at.y))
    }
    for (spot <- spots.iterator) {
      val (x, z) = ((spot.x - square.west) * steps, (spot.z - square.north) * steps)
      if (x > 0.5 && z > 0.5 && x < side - 0.5 && z < side - 0.5) net.add(onGrid(x), onGrid(z))
    }
    for (line <- firsts; k <- FastRange(line.length - 1)) if (line(k) != line(k + 1)) net.fix(line(k), line(k + 1))
    result(net)
  }

  private def onGrid(value: Double): Int = Math.clamp(Math.rint(value).toLong, 0, side)

  /** the pieces of a line within the cell, on the grid; a point on the border is reckoned from the ends of its segment in one order, so that the cell beside finds the same */
  private def cut(line: FlatArray[GroundPoint], isEdge: Boolean): Unit = {
    val piece = mutable.ArrayBuffer.empty[Coordinate]
    def finish(): Unit = {
      if (piece.length > 1) {
        strings.add(new NodedSegmentString(piece.toArray, null))
        pointCount += piece.length
      }
      piece.clear()
    }
    def put(x: Double, z: Double): Unit = {
      val (gridX, gridZ) = (Math.rint(x), Math.rint(z))
      if (piece.isEmpty || piece.last.x != gridX || piece.last.y != gridZ) piece += new Coordinate(gridX, gridZ)
    }
    for (i <- FastRange(line.size - 1)) {
      val (from, to) = (line(i), line(i + 1))
      val isForward = from.x < to.x || from.x == to.x && from.z <= to.z
      val (a, b) = if (isForward) (from, to) else (to, from)
      val (ax, az, bx, bz) = (a.x - square.west, a.z - square.north, b.x - square.west, b.z - square.north)
      val size = square.side
      var (first, last) = (0.0, 1.0)
      var isOut = false
      def limit(at: Double, way: Double): Unit = {
        // at + way * share has to be from 0 to the size
        if (way == 0) { if (at < 0 || at > size) isOut = true }
        else {
          val (s, t) = (-at / way, (size - at) / way)
          first = Math.max(first, Math.min(s, t))
          last = Math.min(last, Math.max(s, t))
        }
      }
      limit(ax, bx - ax)
      limit(az, bz - az)
      // vertices on the border are those of the border itself and of what crosses it, for these the cell beside has too
      if (!isEdge && (ax == bx && (ax == 0 || ax == size) || az == bz && (az == 0 || az == size))) isOut = true
      if (isOut || first >= last) finish() else {
        def place(share: Double): GroundPoint = {
          // from the nearer whole one of its ends
          if (share <= 0) GroundPoint(ax, az) else if (share >= 1) GroundPoint(bx, bz) else {
            val (x, z) = (ax + (bx - ax) * share, az + (bz - az) * share)
            GroundPoint(onBorder(x), onBorder(z))
          }
        }
        val (p, q) = (place(first), place(last))
        val (begins, ends) = if (isForward) (p, q) else (q, p)
        val (comesIn, goesOut) = if (isForward) (first > 0, last < 1) else (last < 1, first > 0)
        if (comesIn) finish()
        put(begins.x * steps, begins.z * steps)
        bend(begins, ends, 0, put)
        put(ends.x * steps, ends.z * steps)
        if (goesOut) finish()
      }
    }
    finish()
  }

  private def onBorder(value: Double): Double = if (value < 1e-6) 0 else if (value > square.side - 1e-6) square.side else value

  private def bend(from: GroundPoint, to: GroundPoint, depth: Int, put: (Double, Double) => Unit): Unit =
    if (depth < 8 && (to - from).length > 4 && isBent(GroundPoint(from.x + square.west, from.z + square.north), GroundPoint(to.x + square.west, to.z + square.north))) {
      val middle = (from + to) * 0.5
      bend(from, middle, depth + 1, put)
      put(middle.x * steps, middle.z * steps)
      bend(middle, to, depth + 1, put)
    }

  private def result(net: Triangulator): GroundPartition = {
    val points = FlatArray[GroundPoint](net.points)
    for (i <- FastRange(net.points)) points(i) = GroundPoint(square.west + net.x(i) / steps, square.north + net.z(i) / steps)
    val count = net.triangles
    val regions = Array.fill(count)(-1)
    val samples = FlatBuffer[GroundPoint]()
    val sizes = Array.newBuilder[Double]
    val open = new Array[Int](count)
    var regionCount = 0
    for (seed <- FastRange(count)) if (regions(seed) < 0) {
      var (depth, largest, size) = (1, 0.0, 0.0)
      var sample = GroundPoint(0, 0)
      open(0) = seed
      regions(seed) = regionCount
      while (depth > 0) {
        depth -= 1
        val t = open(depth)
        val (a, b, c) = (points(net.corners(3 * t)), points(net.corners(3 * t + 1)), points(net.corners(3 * t + 2)))
        val area = ((b.x - a.x) * (c.z - a.z) - (b.z - a.z) * (c.x - a.x)) / 2
        size += area
        // thin ones lie near a border
        val longest = Math.max((b - a).length, Math.max((c - b).length, (a - c).length))
        val depthOfIt = if (longest > 0) area / longest else 0.0
        if (depthOfIt >= largest) {
          largest = depthOfIt
          sample = (a + b + c) * (1.0 / 3)
        }
        for (e <- FastRange(3 * t, 3 * t + 3)) {
          val twin = net.twins(e)
          if (twin >= 0 && !net.fixed(e) && regions(twin / 3) < 0) {
            regions(twin / 3) = regionCount
            open(depth) = twin / 3
            depth += 1
          }
        }
      }
      samples += sample
      sizes += size
      regionCount += 1
    }
    // turned round, for the triangulator goes clockwise as seen from above: corner k is where edge k of it ended
    val corners = new Array[Int](count * 3)
    val across = new Array[Int](count * 3)
    def turned(e: Int): Int = e - e % 3 + (2 - e % 3)
    for (e <- FastRange(count * 3)) {
      corners(turned(e)) = net.corners(net.next(e))
      across(turned(e)) = if (net.twins(e) < 0) -1 else turned(net.twins(e))
    }
    new GroundPartition(points, corners, across, regions, FlatArray.from(samples), sizes.result(), net.broken)
  }
}


private object PartitionMaker {
  /** the number of a place of 1024 × 1024 along a curve that goes through all of them and seldom leaps */
  def alongCurve(x: Int, z: Int): Int = {
    var (at, u, v, side) = (0, x, z, 512)
    while (side > 0) {
      val (right, down) = (if ((u & side) > 0) 1 else 0, if ((v & side) > 0) 1 else 0)
      at += side * side * ((3 * right) ^ down)
      if (down == 0) {
        if (right == 1) {
          u = 1023 - u
          v = 1023 - v
        }
        val t = u
        u = v
        v = t
      }
      side /= 2
    }
    at
  }
}
