package me.kright.prostor.scenery.around

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{HeightMap, Mesh, Uv}
import me.kright.prostor.region.{GroundPoint, GroundShape, Jts}
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.operation.distance.IndexedFacetDistance
import org.locationtech.jts.operation.overlayng.OverlayNG
import org.locationtech.jts.triangulate.polygon.ConstrainedDelaunayTriangulator

import java.lang.foreign.Arena
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters.*

/** The ground of a square of the land around: a net of heights, and where water comes the net is cut at its true shore. There is no bed: nobody sees through this water. */
final class LandGround(val x: Double, val z: Double, val side: Double, land: LandAround) {
  import LandGround.*

  private val step = side / cells
  /** on the square and somewhat beyond, so that neighbours reckon the same banks */
  private val around: Geometry = LandSheets.waterIn(land, x - reach, z - reach, side + 2 * reach)
  /** on the square */
  val water: Geometry = if (around.isEmpty) around else Jts.overlay(around, GroundShape.rectangle(x, z, x + side, z + side).toJts, OverlayNG.INTERSECTION)

  /** The land comes down to its waters: from the shore on it is no steeper than a bank. */
  val heights: HeightMap = {
    val toShore = if (around.isEmpty) null else new IndexedFacetDistance(around)
    val values = ArrayView2dFlat[Double](cells + 1, cells + 1)
    for (row <- FastRange(cells + 1); column <- FastRange(cells + 1)) {
      val (atX, atZ) = (x + column * step, z + row * step)
      val height = land.height(atX, atZ)
      val far = if (toShore == null) reach else toShore.distance(Jts.factory.createPoint(Jts.coordinate(GroundPoint(atX, atZ))))
      values(row, column) = if (far >= reach) height else {
        val shore = shoreAt(atX, atZ)
        Math.clamp(height, shore, shore + far * steepest)
      }
    }
    new HeightMap(x, z, step, values)
  }

  private def reach: Double = 1.5 * step

  private def shoreAt(x: Double, z: Double): Double = land.water(x, z) + overWater

  /** Its zero is the middle of the square. Its border goes down under the neighbours: they are not as fine as this one, or finer, and would show a crack. None where all is water. */
  def mesh(using Arena): Option[Mesh] = {
    val points = ArrayBuffer[Pga3dPoint]()
    val triangles = ArrayBuffer[Int]()
    val corners = Array.fill((cells + 1) * (cells + 1))(-1)

    def add(x: Double, y: Double, z: Double): Int = {
      points += Pga3dPoint(x - this.x - side / 2, y, z - this.z - side / 2)
      points.size - 1
    }

    /** the vertex of a corner of the net */
    def corner(column: Int, row: Int): Int = {
      val i = row * (cells + 1) + column
      if (corners(i) < 0) corners(i) = add(x + column * step, heights.heights(row, column), z + row * step)
      corners(i)
    }

    /** from one vertex to another with the ground to the left */
    def wall(from: Int, to: Int, down: Double, out: Double): Unit = {
      val (a, b) = (points(from), points(to))
      val (alongX, alongZ) = (b.x - a.x, b.z - a.z)
      val length = Math.max(Math.hypot(alongX, alongZ), 1e-6)
      val (outX, outZ) = (-alongZ / length * out, alongX / length * out)
      points += Pga3dPoint(a.x + outX, a.y - down, a.z + outZ)
      points += Pga3dPoint(b.x + outX, b.y - down, b.z + outZ)
      triangles ++= Array(points.size - 2, points.size - 1, to, points.size - 2, to, from)
    }

    def skirt(from: Int, to: Int): Unit = wall(from, to, down = 0.25 * step, out = 0.03 * step)

    /** cut as those of a [[HeightMap]]: a house stands on what is drawn */
    def dry(column: Int, row: Int): Unit = {
      val (northWest, southWest, southEast, northEast) = (corner(column, row), corner(column, row + 1), corner(column + 1, row + 1), corner(column + 1, row))
      triangles ++= Array(northWest, southWest, southEast, northWest, southEast, northEast)
      if (column == 0) skirt(northWest, southWest)
      if (row == cells - 1) skirt(southWest, southEast)
      if (column == cells - 1) skirt(southEast, northEast)
      if (row == 0) skirt(northEast, northWest)
    }

    def shore(column: Int, row: Int, wet: Geometry): Unit = {
      val (west, north) = (x + column * step, z + row * step)
      val (east, south) = (west + step, north + step)
      for (piece <- GroundShape.of(Jts.overlay(GroundShape.rectangle(west, north, east, south).toJts, wet, OverlayNG.DIFFERENCE))) {
        val numbers = mutable.HashMap[(Double, Double), Int]()

        def vertex(atX: Double, atZ: Double): Int = numbers.getOrElseUpdate((atX, atZ),
          if ((atX == west || atX == east) && (atZ == north || atZ == south)) corner(if (atX == west) column else column + 1, if (atZ == north) row else row + 1) else add(atX, shoreAt(atX, atZ), atZ))

        for (triangle <- new ConstrainedDelaunayTriangulator(piece.toJts).getTriangles.nn.asScala) triangles ++= LandSheets.turned(triangle).map(at => vertex(at.x, at.y))
        for (ring <- piece.rings; i <- FastRange(ring.size)) {
          val (from, to) = (ring(i), ring((i + 1) % ring.size))
          val isOfNet = from.x == to.x && (from.x == west || from.x == east) || from.z == to.z && (from.z == north || from.z == south)
          val isOfBorder = from.x == to.x && (from.x == x || from.x == x + side) || from.z == to.z && (from.z == z || from.z == z + side)
          if (isOfBorder) skirt(vertex(from.x, from.z), vertex(to.x, to.z))
          else if (!isOfNet) wall(vertex(from.x, from.z), vertex(to.x, to.z), down = 2 * overWater, out = 0)
        }
      }
    }

    /** @param wet the water of these cells */
    def cut(column: Int, row: Int, count: Int, wet: Geometry): Unit = {
      val size = count * step
      if (wet.isEmpty) for (i <- FastRange(count); k <- FastRange(count)) dry(column + k, row + i)
      else if (wet.getArea < size * size) {
        if (count == 1) shore(column, row, wet) else {
          val half = count / 2
          for (i <- FastRange(2); k <- FastRange(2)) {
            val (west, north) = (x + (column + k * half) * step, z + (row + i * half) * step)
            cut(column + k * half, row + i * half, half, Jts.overlay(wet, GroundShape.rectangle(west, north, west + half * step, north + half * step).toJts, OverlayNG.INTERSECTION))
          }
        }
      }
    }

    cut(0, 0, cells, water)
    val places = FlatArray.from(points)
    if (places.size == 0) None else Some(Mesh("land", places, triangles.toArray, uvs = uvs(places, side), normals = normals(places)))
  }

  private def normals(points: FlatArray[Pga3dPoint]): FlatArray[Pga3dVector] =
    FlatArray.tabulate[Pga3dVector](points.size) { i =>
      val (atX, atZ) = (x + side / 2 + points(i).x, z + side / 2 + points(i).z)
      Pga3dVector(land.height(atX - step, atZ) - land.height(atX + step, atZ), 2 * step, land.height(atX, atZ - step) - land.height(atX, atZ + step)).normalizedByNorm
    }
}


object LandGround {
  /** along a side, a power of two */
  private inline val cells = 32
  /** metres from the water up to the ground at its shore */
  private inline val overWater = 0.4
  /** of a bank, metres up on a metre */
  private inline val steepest = 0.5

  /** of the picture that lies on a square, from its middle */
  def uvs(points: FlatArray[Pga3dPoint], side: Double): FlatArray[Uv] = FlatArray.tabulate[Uv](points.size)(i => Uv(points(i).x / side + 0.5, points(i).z / side + 0.5))
}
