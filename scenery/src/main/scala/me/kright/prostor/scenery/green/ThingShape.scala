package me.kright.prostor.scenery.green

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Faces put together to one mesh of one material, each with a colour and a [[ThingFinish]]. They may be told in any direction: each looks away from a point inside of the thing. */
final class ThingShape {
  private val faces = ArrayBuffer.empty[ThingFace]

  def face(finish: ThingFinish, color: LinearColor, inside: Pga3dPoint, corners: Pga3dPoint*): Unit = {
    val outline = corners.distinct.to(ArraySeq)
    if (outline.size > 2) {
      val normal = ThingShape.normal(outline)
      if (!normal.x.isNaN) faces += (if (normal.antiDotI(outline(0) - inside) >= 0) ThingFace(finish, color, outline, normal) else ThingFace(finish, color, outline.reverse, -normal))
    }
  }

  /** Seen from where its corners go against the clock. */
  def patch(finish: ThingFinish, color: LinearColor, corners: Pga3dPoint*): Unit = {
    val outline = corners.distinct.to(ArraySeq)
    if (outline.size > 2) {
      val normal = ThingShape.normal(outline)
      if (!normal.x.isNaN) faces += ThingFace(finish, color, outline, normal)
    }
  }

  /** seen from both sides */
  def sheet(finish: ThingFinish, color: LinearColor, corners: Pga3dPoint*): Unit = {
    val up = ThingShape.normal(corners.to(ArraySeq))
    for (side <- Array(-1, 1)) face(finish, color, corners(0) + up * side, corners*)
  }

  def box(finish: ThingFinish, color: LinearColor, x: Double, y: Double, z: Double, toX: Double, toY: Double, toZ: Double): Unit = {
    val middle = Pga3dPoint((x + toX) / 2, (y + toY) / 2, (z + toZ) / 2)
    def at(i: Int): Pga3dPoint = Pga3dPoint(if ((i & 1) == 0) x else toX, if ((i & 2) == 0) y else toY, if ((i & 4) == 0) z else toZ)
    for ((a, b, c, d) <- Array((0, 1, 3, 2), (4, 5, 7, 6), (0, 2, 6, 4), (1, 3, 7, 5), (0, 1, 5, 4), (2, 3, 7, 6))) face(finish, color, middle, at(a), at(b), at(c), at(d))
  }

  /** a rod with four sides */
  def bar(finish: ThingFinish, color: LinearColor, from: Pga3dPoint, to: Pga3dPoint, thickness: Double): Unit = {
    val way = (to - from).normalizedByNorm
    val aside = Pga3dVector.crossRightHanded(way, if (Math.abs(way.y) > 0.9) Pga3dVector(1, 0, 0) else Pga3dVector(0, 1, 0)).normalizedByNorm * (thickness / 2)
    val over = Pga3dVector.crossRightHanded(way, aside)
    val middle = from + (to - from) * 0.5
    val edges = Array(aside + over, over - aside, -aside - over, aside - over)
    for (i <- 0 until 4) face(finish, color, middle, from + edges(i), from + edges((i + 1) % 4), to + edges((i + 1) % 4), to + edges(i))
    face(finish, color, middle, edges.map(from + _)*)
    face(finish, color, middle, edges.map(to + _)*)
  }

  /** a post, a bowl, a ball
   *
   * @param outline radii and heights over the foot, from below to above; what is hollow goes down again inside */
  def turned(finish: ThingFinish, color: LinearColor, foot: Pga3dPoint, sides: Int, outline: (Double, Double)*): Unit = {
    def at(radius: Double, y: Double, i: Int): Pga3dPoint = {
      val angle = 2 * Math.PI * (i % sides + 0.5) / sides
      foot + Pga3dVector(radius * Math.sin(angle), y, radius * Math.cos(angle))
    }

    for (((radius, y), (toRadius, toY)) <- outline.zip(outline.drop(1)); i <- 0 until sides) {
      val angle = 2 * Math.PI * (i + 1.0) / sides
      // outwards is to the right of who goes along the outline
      val out = Pga3dVector((toY - y) * Math.sin(angle), radius - toRadius, (toY - y) * Math.cos(angle))
      val corner = at(radius, y, i)
      face(finish, color, corner - out, corner, at(radius, y, i + 1), at(toRadius, toY, i + 1), at(toRadius, toY, i))
    }
  }

  /** @param axis along x, as of a wheel */
  def wheel(finish: ThingFinish, color: LinearColor, middle: Pga3dPoint, radius: Double, halfWidth: Double, sides: Int): Unit = {
    def rim(x: Double, i: Int): Pga3dPoint = {
      val angle = 2 * Math.PI * (i % sides) / sides
      middle + Pga3dVector(x, radius * Math.cos(angle), radius * Math.sin(angle))
    }
    for (i <- 0 until sides) face(finish, color, middle, rim(-halfWidth, i), rim(-halfWidth, i + 1), rim(halfWidth, i + 1), rim(halfWidth, i))
    for (x <- Array(-halfWidth, halfWidth)) face(finish, color, middle, Array.tabulate(sides)(rim(x, _))*)
  }

  /** @param smoothUnder radians between two faces of one finish and colour whose edge is not seen */
  def mesh(name: String, smoothUnder: Double = 0.6)(using Arena): Mesh = {
    val around = mutable.HashMap.empty[(Long, Long, Long), ArrayBuffer[ThingFace]]
    for (face <- faces; corner <- face.corners) around.getOrElseUpdate(ThingShape.key(corner), ArrayBuffer.empty) += face
    val least = Math.cos(smoothUnder)

    val corners = faces.iterator.flatMap(face => face.corners.iterator.map(face -> _)).toArray
    val normals = corners.map { (face, corner) =>
      var sum = Pga3dVector(0, 0, 0)
      for (other <- around(ThingShape.key(corner)) if other.finish == face.finish && other.normal.antiDotI(face.normal) >= least) sum = sum + other.normal
      sum.normalizedByNorm
    }
    val triangles = ArrayBuffer.empty[Int]
    var first = 0
    for (face <- faces) {
      for (i <- 1 until face.corners.size - 1) triangles ++= Array(first, first + i, first + i + 1)
      first += face.corners.size
    }
    val made = Mesh(name, FlatArray.from(corners.map(_._2)), triangles.toArray, uvs = FlatArray.from(corners.map((face, _) => Uv(face.finish.ordinal, 1))), normals = FlatArray.from(normals))
    var i = -1
    made.colored { (_, _) =>
      i += 1
      corners(i)._1.color
    }
  }
}


object ThingShape {
  private def normal(corners: ArraySeq[Pga3dPoint]): Pga3dVector = {
    var sum = Pga3dVector(0, 0, 0)
    for (i <- 1 until corners.size - 1) sum = sum + Pga3dVector.crossRightHanded(corners(i) - corners(0), corners(i + 1) - corners(0))
    sum.normalizedByNorm
  }

  private def key(at: Pga3dPoint): (Long, Long, Long) = (Math.round(at.x * 2000), Math.round(at.y * 2000), Math.round(at.z * 2000))
}


private final class ThingFace(val finish: ThingFinish, val color: LinearColor, val corners: ArraySeq[Pga3dPoint], val normal: Pga3dVector)
