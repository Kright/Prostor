package me.kright.prostor.region

import me.kright.gametools.flatarray.{FlatArray, FlatBuffer, FlatView}
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.WorldCell
import org.locationtech.jts.geom.LineString

import scala.collection.immutable.ArraySeq

/** Two points or more, no two neighbours alike; a closed one ends where it begins. */
final class GroundLine(val points: FlatArray[GroundPoint]) {
  require(points.size >= 2, s"a line of ${points.size} points")

  def isClosed: Boolean = points(0) == points(points.size - 1)

  lazy val length: Double = {
    var sum = 0.0
    for (i <- FastRange(points.size - 1)) sum += (points(i + 1) - points(i)).length
    sum
  }

  /** the place so many metres from its beginning, no farther than its end, and the unit way there: `place + way.right * 6` lies 6 m to the right */
  def at(metres: Double): (place: GroundPoint, way: GroundPoint) = {
    var left = Math.max(metres, 0)
    var i = 0
    while (i < points.size - 2 && left > (points(i + 1) - points(i)).length) {
      left -= (points(i + 1) - points(i)).length
      i += 1
    }
    val way = points(i + 1) - points(i)
    val unit = way * (1 / way.length)
    (points(i) + unit * Math.min(left, way.length), unit)
  }

  /** To the right at a point of it; in a bend longer than 1, by as much as keeps `points(i) + rightAt(i) * offset` as far from both pieces. */
  def rightAt(i: Int): GroundPoint = {
    def ofPiece(k: Int): GroundPoint = {
      val way = points(k + 1) - points(k)
      way.right * (1 / way.length)
    }
    val (before, after) = (ofPiece(Math.max(0, i - 1)), ofPiece(Math.min(points.size - 2, i)))
    (before + after) * (1 / Math.max(1 + before.x * after.x + before.z * after.z, 0.5))
  }

  /** its pieces in a square, each as the line goes; a piece along the border belongs to the cell to the south or the east of it */
  def within(square: WorldCell): ArraySeq[GroundLine] = {
    val pieces = ArraySeq.newBuilder[GroundLine]
    val piece = FlatBuffer[GroundPoint]()
    def finish(): Unit = {
      if (piece.size > 1) pieces += new GroundLine(FlatArray.from(piece: FlatView[GroundPoint]))
      piece.clear()
    }
    for (i <- FastRange(points.size - 1)) {
      val (a, b) = (points(i), points(i + 1))
      val way = b - a
      // shares of the way where it comes in and goes out
      val (inX, outX) = GroundLine.sharesWithin(a.x, way.x, square.west, square.east)
      val (inZ, outZ) = GroundLine.sharesWithin(a.z, way.z, square.north, square.south)
      val (from, to) = (Math.max(inX, inZ), Math.min(outX, outZ))
      if (from < to) {
        val (first, last) = (if (from == 0) a else Jts.rounded(a + way * from), if (to == 1) b else Jts.rounded(a + way * to))
        if (piece.size == 0 || piece(piece.size - 1) != first) {
          finish()
          piece += first
        }
        if (last != piece(piece.size - 1)) piece += last
        if (to < 1) finish()
      } else finish()
    }
    finish()
    pieces.result()
  }

  /** its points, to put them together with others */
  def toSeq: ArraySeq[GroundPoint] = ArraySeq.tabulate(points.size)(points(_))

  def toJts: LineString = Jts.factory.createLineString(Jts.coordinates(points, isRing = false)).nn
}


object GroundLine {
  /** straight from point to point; one that is told twice in a row counts once */
  def of(points: GroundPoint*): GroundLine = {
    val kept = FlatBuffer[GroundPoint]()
    for (point <- points; place = Jts.rounded(point)) if (kept.size == 0 || kept(kept.size - 1) != place) kept += place
    require(kept.size >= 2, s"a line needs two points at least, and has ${if (kept.size == 0) "none" else s"one, at ${kept(0).x}, ${kept(0).z}"}")

    new GroundLine(FlatArray.from(kept: FlatView[GroundPoint]))
  }

  /** Through all of them with bends in between; they stay points of the line, so other streets can meet it there.
   *
   * @param step metres from a point to the next along a bend */
  def curved(points: ArraySeq[GroundPoint], step: Double = 6): GroundLine = {
    val fixed = of(points*).points
    if (fixed.size == 2) return new GroundLine(fixed)
    val isClosed = fixed(0) == fixed(fixed.size - 1)

    def way(i: Int): GroundPoint = {
      val before = if (i > 0) fixed(i - 1) else if (isClosed) fixed(fixed.size - 2) else fixed(0)
      val after = if (i < fixed.size - 1) fixed(i + 1) else if (isClosed) fixed(1) else fixed(i)
      val along = after - before
      along * (1 / Math.max(along.length, 1e-9))
    }

    val all = ArraySeq.newBuilder[GroundPoint]
    for (i <- 0 until fixed.size - 1) {
      val (from, to) = (fixed(i), fixed(i + 1))
      val length = (to - from).length
      val (out, in) = (way(i) * length, way(i + 1) * length)
      val count = if (step > 0) Math.max(1, Math.ceil(length / step).toInt) else 1
      all += from
      for (k <- 1 until count) {
        val t = k / count.toDouble
        val (square, cube) = (t * t, t * t * t)
        all += from * (2 * cube - 3 * square + 1) + out * (cube - 2 * square + t) + to * (3 * square - 2 * cube) + in * (cube - square)
      }
    }
    all += fixed(fixed.size - 1)
    of(all.result()*)
  }

  /** where from + way * share is within two bounds, for shares from 0 to 1; the first is not less than the second if nowhere */
  private def sharesWithin(from: Double, way: Double, least: Double, most: Double): (Double, Double) =
    if (way == 0) (if (from >= least && from < most) (0, 1) else (1, 0))
    else {
      val (a, b) = ((least - from) / way, (most - from) / way)
      (Math.clamp(Math.min(a, b), 0.0, 1.0), Math.clamp(Math.max(a, b), 0.0, 1.0))
    }
}
