package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.WorldCell
import org.locationtech.jts.algorithm.MinimumAreaRectangle
import org.locationtech.jts.geom.{Geometry, Polygon}
import org.locationtech.jts.operation.valid.IsValidOp

import scala.collection.immutable.ArraySeq

/** A piece of the ground with a border that does not cross itself. Rings do not repeat their first point.
 *
 * @param outline goes counterclockwise as seen from above
 * @param holes   go clockwise */
final class GroundShape(val outline: FlatArray[GroundPoint], val holes: ArraySeq[FlatArray[GroundPoint]] = ArraySeq.empty) {
  require(outline.size >= 3 && holes.forall(_.size >= 3), "a ring has three points at least")

  /** the outline, then the holes */
  def rings: ArraySeq[FlatArray[GroundPoint]] = outline +: holes

  /** of all [[rings]], one after another; an edge has the number of the corner where it begins */
  def corners: ArraySeq[GroundPoint] = rings.flatMap(ring => ArraySeq.tabulate(ring.size)(ring(_)))

  /** of each of [[corners]] the number of the one after it in its ring */
  def nextCorners: Array[Int] = {
    var first = 0
    rings.flatMap { ring =>
      first += ring.size
      ArraySeq.tabulate(ring.size)(i => first - ring.size + (i + 1) % ring.size)
    }.toArray
  }

  /** m² */
  lazy val area: Double = GroundShape.signedArea(outline) + holes.map(GroundShape.signedArea).sum

  /** of its weight, which lies outside a shape like a horseshoe */
  lazy val middle: GroundPoint = {
    val at = toJts.getCentroid.nn
    GroundPoint(at.getX, at.getY)
  }

  /** the sides of the least rectangle around it, as ways along them, the longer first */
  lazy val sides: (long: GroundPoint, short: GroundPoint) = {
    val box = MinimumAreaRectangle.getMinimumRectangle(toJts).nn.getCoordinates.nn
    val (first, second) = if (box.length < 5) (GroundPoint(1, 0), GroundPoint(0, 1)) else (GroundPoint(box(1).x - box(0).x, box(1).y - box(0).y), GroundPoint(box(2).x - box(1).x, box(2).y - box(1).y))
    if (first.length >= second.length) (first, second) else (second, first)
  }

  /** metres across a house whose wings go around courts or side by side */
  def wing: Double = 2 * area / toJts.getLength

  /** the border belongs to it or not */
  def contains(x: Double, z: Double): Boolean = GroundShape.isWithin(outline, x, z) && !holes.exists(GroundShape.isWithin(_, x, z))

  /** the same, counted from another place */
  def from(place: GroundPoint): GroundShape = {
    def moved(ring: FlatArray[GroundPoint]): FlatArray[GroundPoint] = FlatArray.tabulate[GroundPoint](ring.size)(i => ring(i) - place)

    new GroundShape(moved(outline), holes.map(moved))
  }

  /** y of JTS is our z */
  def toJts: Polygon =
    Jts.factory.createPolygon(Jts.ring(outline), holes.map(Jts.ring).toArray).nn

  /** Throws where rings cross themselves or each other, or go the wrong way around; `name` is what the words call it. */
  def requireSimple(name: String): Unit = {
    val fault = new IsValidOp(toJts).getValidationError
    if (fault != null) {
      val at = fault.getCoordinate.nn
      throw new IllegalArgumentException(f"$name crosses or touches itself at ${at.x}%.1f, ${at.y}%.1f: give its corners in the order in which one walks around it")
    }
    require(GroundShape.signedArea(outline) > 0 && holes.forall(GroundShape.signedArea(_) < 0), s"$name goes clockwise as seen from above, or a hole of it does not: GroundShape.of(corners) turns both")
  }
}


object GroundShape {
  def rectangle(west: Double, north: Double, east: Double, south: Double): GroundShape =
    new GroundShape(FlatArray(GroundPoint(west, north), GroundPoint(west, south), GroundPoint(east, south), GroundPoint(east, north)))

  def of(square: WorldCell): GroundShape = rectangle(square.west, square.north, square.east, square.south)

  /** a rectangle turned to a way
   *
   * @param length along the way, `width` across it */
  def along(way: GroundPoint, middle: GroundPoint, length: Double, width: Double): GroundShape = {
    val (ahead, aside) = (way * (length / 2 / way.length), way.right * (width / 2 / way.length))
    of(ArraySeq(middle - ahead - aside, middle + ahead - aside, middle + ahead + aside, middle - ahead + aside))
  }

  /** By its corners as one walks around it, either way; the first may come again at the end. It says so where the border crosses itself. */
  def of(corners: ArraySeq[GroundPoint], holes: ArraySeq[ArraySeq[GroundPoint]] = ArraySeq.empty): GroundShape =
    ofRings(corners.map(Jts.rounded), holes.map(_.map(Jts.rounded))) match {
      case Some(shape) if shape.holes.length == holes.length =>
        shape.requireSimple("an outline")
        shape
      case _ => throw new IllegalArgumentException(s"an outline of ${corners.length} corners${if (holes.isEmpty) "" else s" with holes of ${holes.map(_.length).mkString(", ")}"}: a ring has three at least")
    }

  /** All polygons of whatever JTS gives, their rings turned as ours go; lines and points in it are left out. */
  def of(geometry: Geometry): ArraySeq[GroundShape] = {
    val shapes = ArraySeq.newBuilder[GroundShape]
    for (i <- 0 until geometry.getNumGeometries) geometry.getGeometryN(i) match {
      case polygon: Polygon if !polygon.isEmpty =>
        val holes = ArraySeq.tabulate(polygon.getNumInteriorRing)(hole => Jts.points(polygon.getInteriorRingN(hole).nn, isOutline = false))
        shapes += new GroundShape(Jts.points(polygon.getExteriorRing.nn, isOutline = true), holes)
      case one if one.getNumGeometries > 1 => shapes ++= of(one)
      case _ =>
    }
    shapes.result()
  }

  /** @param outline and the holes as a file has them: with their first point again at the end or not, turned either way; none if it has less than three points */
  def ofRings(outline: ArraySeq[GroundPoint], holes: ArraySeq[ArraySeq[GroundPoint]]): Option[GroundShape] = {
    def turned(ring: ArraySeq[GroundPoint], isOutline: Boolean): Option[FlatArray[GroundPoint]] = {
      val open = if (ring.length > 1 && ring.head == ring.last) ring.init else ring
      if (open.length < 3) None else {
        val points = open.to(FlatArray)
        Some(if (signedArea(points) > 0 == isOutline) points else open.reverse.to(FlatArray))
      }
    }
    turned(outline, isOutline = true).map(new GroundShape(_, holes.flatMap(turned(_, isOutline = false))))
  }

  /** m², more than zero if it goes counterclockwise as seen from above */
  def signedArea(ring: FlatArray[GroundPoint]): Double = {
    var sum = 0.0
    val first = ring(0)
    for (i <- FastRange(1, ring.size - 1)) {
      val (a, b) = (ring(i) - first, ring(i + 1) - first)
      sum += a.z * b.x - a.x * b.z
    }
    sum / 2
  }

  private def isWithin(ring: FlatArray[GroundPoint], x: Double, z: Double): Boolean = {
    var isInside = false
    var before = ring(ring.size - 1)
    for (i <- FastRange(ring.size)) {
      val point = ring(i)
      if (point.z > z != before.z > z && x < point.x + (z - point.z) / (before.z - point.z) * (before.x - point.x)) isInside = !isInside
      before = point
    }
    isInside
  }
}
