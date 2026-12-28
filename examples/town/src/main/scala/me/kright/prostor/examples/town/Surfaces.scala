package me.kright.prostor.examples.town

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.mutable.ArrayBuffer

/** Flat faces of one material, put together to one mesh. Their corners go counter-clockwise for who sees them. */
final class Surfaces {
  private val points = ArrayBuffer.empty[Pga3dPoint]
  private val normals = ArrayBuffer.empty[Pga3dVector]
  private val uvs = ArrayBuffer.empty[Uv]
  private val colors = ArrayBuffer.empty[(LinearColor, Double)]
  private val triangles = ArrayBuffer.empty[Int]

  def isEmpty: Boolean = points.isEmpty

  /** in metres along the face, to the right and up, wherever it is */
  def face(coat: Coat, corners: Pga3dPoint*): Unit = rained(coat, corners*)(_ => 0)

  /** @param wet from 0 to 1, for each corner: how much of the rain from above has run there */
  def rained(coat: Coat, corners: Pga3dPoint*)(wet: Pga3dPoint => Double): Unit = {
    val normal = Surfaces.normal(corners)
    val right = if (Math.abs(normal.y) > 0.99) Pga3dVector(1, 0, 0) else Pga3dVector.crossRightHanded(Pga3dVector(0, 1, 0), normal).normalizedByNorm
    val up = Pga3dVector.crossRightHanded(normal, right)
    put(corners, normal, coat.color, point => (coat.finish.ordinal + 0.1 + 0.8 * wet(point)) / Surfaces.finishes)(point => Uv(point.toVectorUnsafe.antiDotI(right), point.toVectorUnsafe.antiDotI(up)))
  }

  /** with a picture, or a code, of one's own
   *
   * @param uv for each corner */
  def picture(color: LinearColor, alpha: Double, uv: Seq[Uv], corners: Pga3dPoint*): Unit = {
    val ofCorners = corners.zip(uv).toMap
    put(corners, Surfaces.normal(corners), color, _ => alpha)(ofCorners)
  }

  private def put(corners: Seq[Pga3dPoint], normal: Pga3dVector, color: LinearColor, alpha: Pga3dPoint => Double)(uv: Pga3dPoint => Uv): Unit = {
    val first = points.size
    for (corner <- corners) {
      points += corner
      normals += normal
      uvs += uv(corner)
      colors += ((color, alpha(corner)))
    }
    for (i <- 1 until corners.size - 1; k <- Seq(0, i, i + 1)) triangles += first + k
  }

  /** before a wall, without its back */
  def box(coat: Coat, wall: Wall, u: Double, toU: Double, y: Double, toY: Double, out: Double, toOut: Double): Unit = {
    face(coat, wall.at(u, y, toOut), wall.at(toU, y, toOut), wall.at(toU, toY, toOut), wall.at(u, toY, toOut))
    face(coat, wall.at(u, y, out), wall.at(u, y, toOut), wall.at(u, toY, toOut), wall.at(u, toY, out))
    face(coat, wall.at(toU, y, toOut), wall.at(toU, y, out), wall.at(toU, toY, out), wall.at(toU, toY, toOut))
    face(coat, wall.at(u, toY, toOut), wall.at(toU, toY, toOut), wall.at(toU, toY, out), wall.at(u, toY, out))
    face(coat, wall.at(u, y, out), wall.at(toU, y, out), wall.at(toU, y, toOut), wall.at(u, y, toOut))
  }

  /** a moulding along all of a wall, that meets those of the walls beside it
   *
   * @param outline of its section from below to above, metres out and up */
  def moulding(coat: Coat, wall: Wall)(outline: (Double, Double)*): Unit = {
    for (((out, y), (toOut, toY)) <- outline.zip(outline.drop(1))) {
      face(coat, wall.at(wall.start(out), y, out), wall.at(wall.end(out), y, out), wall.at(wall.end(toOut), toY, toOut), wall.at(wall.start(toOut), toY, toOut))
    }
    // an end that no other wall meets is seen where that one is lower
    val section = outline :+ (0.0, outline.last._2) :+ (0.0, outline.head._2)
    if (wall.left == WallEnd.straight) face(coat, section.distinct.map((out, y) => wall.at(0, y, out))*)
    if (wall.right == WallEnd.straight) face(coat, section.reverse.distinct.map((out, y) => wall.at(wall.length, y, out))*)
  }

  /** straight, with four sides and without its ends */
  def bar(coat: Coat, from: Pga3dPoint, to: Pga3dPoint, thickness: Double): Unit = {
    val way = (to - from).normalizedByNorm
    val aside = Pga3dVector.crossRightHanded(way, if (Math.abs(way.z) > 0.9) Pga3dVector(0, 1, 0) else Pga3dVector(0, 0, 1)).normalizedByNorm * (thickness / 2)
    val over = Pga3dVector.crossRightHanded(way, aside)
    val edges = Seq(aside + over, over - aside, -aside - over, aside - over)
    for ((a, b) <- edges.zip(edges.tail :+ edges.head)) face(coat, from + a, from + b, to + b, to + a)
  }

  /** a turned thing: a column, a spire, a basin
   *
   * @param outline radii and heights, from below to above */
  def turned(coat: Coat, foot: Pga3dPoint, sides: Int)(outline: (Double, Double)*): Unit = {
    def at(radius: Double, y: Double, i: Int): Pga3dPoint = {
      val angle = 2 * Math.PI * (i + 0.5) / sides
      foot + Pga3dVector(radius * Math.sin(angle), y, radius * Math.cos(angle))
    }

    for (((radius, y), (toRadius, toY)) <- outline.zip(outline.drop(1)); i <- 0 until sides) {
      val corners = Seq(at(radius, y, i), at(radius, y, i + 1), at(toRadius, toY, i + 1), at(toRadius, toY, i)).distinct
      if (corners.size > 2) face(coat, corners*)
    }
  }

  def mesh(name: String)(using Arena): Mesh = {
    val made = Mesh(name, FlatArray.from(points), triangles.toArray, FlatArray.from(uvs), FlatArray.from(normals))
    val colorStream = ColorStream.allocate(points.size)
    for (((color, alpha), i) <- colors.zipWithIndex) colorStream.set(i, color, alpha)
    new Mesh(name, made.positions, made.surface, hasTangents = false, colorStream, made.indices, made.lods)
  }
}


object Surfaces {
  /** steps of the alpha of vertices, by which `FacadeMaterial` knows a [[Finish]]; within one it is how wet a place is */
  val finishes = 16

  private def normal(corners: Seq[Pga3dPoint]): Pga3dVector = {
    val sum = corners.indices.map(i => Pga3dVector.crossRightHanded(corners(i) - corners.head, corners((i + 1) % corners.size) - corners.head)).reduce(_ + _)
    sum.normalizedByNorm
  }
}
