package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import org.locationtech.jts.geom.impl.PackedCoordinateSequence
import org.locationtech.jts.geom.{Coordinate, CoordinateSequence, Envelope, Geometry, GeometryFactory, LineString, LinearRing, PrecisionModel}
import org.locationtech.jts.operation.overlayng.{OverlayNG, OverlayNGRobust}
import org.locationtech.jts.operation.polygonize.Polygonizer

import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*

/** The way to JTS and back: its x is ours, its y is our z. */
object Jts {
  /** places are multiples of 1/1024 m, exact in a `Float` up to 16 km: what two cells compute of one border is the same to the bit */
  val steps: Double = 1024

  val factory: GeometryFactory = new GeometryFactory(new PrecisionModel(steps))

  def rounded(place: GroundPoint): GroundPoint = GroundPoint(Math.rint(place.x * steps) / steps, Math.rint(place.z * steps) / steps)

  /** @param isRing closes it by its first point */
  def coordinates(points: FlatArray[GroundPoint], isRing: Boolean): CoordinateSequence = {
    val flat = java.util.Arrays.copyOf(points.array, (points.size + (if (isRing) 1 else 0)) * 2).nn
    if (isRing) System.arraycopy(points.array, 0, flat, points.size * 2, 2)
    new PackedCoordinateSequence.Double(flat, 2, 0)
  }

  def ring(points: FlatArray[GroundPoint]): LinearRing = factory.createLinearRing(coordinates(points, isRing = true)).nn

  /** of a line or a ring as they go, a ring without the point that repeats */
  def points(line: LineString): FlatArray[GroundPoint] = {
    val from = line.getCoordinateSequence.nn
    val result = FlatArray[GroundPoint](from.size - (if (line.isInstanceOf[LinearRing]) 1 else 0))
    for (i <- FastRange(result.size)) result(i) = GroundPoint(from.getX(i), from.getY(i))
    result
  }

  def points(ring: LinearRing, isOutline: Boolean): FlatArray[GroundPoint] = {
    val result = points(ring)
    if (GroundShape.signedArea(result) > 0 == isOutline) result else {
      val turned = FlatArray[GroundPoint](result.size)
      for (i <- FastRange(result.size)) turned(i) = result(result.size - 1 - i)
      turned
    }
  }

  /** On the grid of [[steps]]. Where two areas only touch, nothing is told: a line beside polygons would be refused by the next overlay.
   *
   * @param operation of [[OverlayNG]] */
  def overlay(a: Geometry, b: Geometry, operation: Int): Geometry = {
    val overlay = new OverlayNG(a, b, factory.getPrecisionModel, operation)
    overlay.setStrictMode(true)
    overlay.getResult.nn
  }

  /** of areas, empty for none */
  def union(shapes: ArraySeq[Geometry]): Geometry =
    if (shapes.isEmpty) factory.createPolygon().nn else if (shapes.length == 1) shapes(0) else OverlayNGRobust.union(factory.createGeometryCollection(shapes.toArray[Geometry])).nn

  /** What lines that meet at their ends alone enclose, from the west to the east. `Polygonizer` goes by the hashes of its objects, so its rings begin elsewhere in each run: here at the least x, and of those at the least z. */
  def faces(lines: Geometry): ArraySeq[GroundShape] = {
    val polygonizer = new Polygonizer
    polygonizer.add(lines)
    val shapes = polygonizer.getPolygons.nn.asScala.iterator.flatMap { case face: Geometry => GroundShape.of(face) }.to(ArraySeq)
    val steady = shapes.map(shape => new GroundShape(fromLeast(shape.outline), shape.holes.map(fromLeast).sortBy(hole => (hole(0).x, hole(0).z))))
    steady.sortBy { shape =>
      val around = box(shape.outline)
      (around.getMinX, around.getMinY, around.getMaxY, around.getMaxX, shape.outline(0).z)
    }
  }

  private def fromLeast(ring: FlatArray[GroundPoint]): FlatArray[GroundPoint] = {
    val first = (0 until ring.size).minBy(i => (ring(i).x, ring(i).z))
    FlatArray.tabulate[GroundPoint](ring.size)(i => ring((first + i) % ring.size))
  }

  /** a new one, as all here, so it may be made wider */
  def box(from: GroundPoint, to: GroundPoint): Envelope = new Envelope(from.x, to.x, from.z, to.z)

  def box(points: FlatArray[GroundPoint]): Envelope = {
    val box = new Envelope()
    for (i <- FastRange(points.size)) box.expandToInclude(points(i).x, points(i).z)
    box
  }

  def coordinate(point: GroundPoint): Coordinate = new Coordinate(point.x, point.z)
}
