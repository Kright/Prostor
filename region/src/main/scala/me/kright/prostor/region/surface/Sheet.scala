package me.kright.prostor.region.surface

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.region.GroundCover

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** Triangles of a cell that are put together one by one, counted from its middle. The numbers of a vertex: x, y, z, its normal, u, v and a colour with its alpha. */
final class Sheet(middleX: Double, middleZ: Double) {
  private var numbers = new Array[Float](Sheet.stride * 4096)
  private var corners = new Array[Int](3 * 4096)
  private var vertexCount, cornerCount = 0

  def isEmpty: Boolean = cornerCount == 0

  def triangles: Int = cornerCount / 3

  def vertices: Int = vertexCount

  /** the vertex of a corner, three for each triangle */
  def corner(i: Int): Int = corners(i)

  /** x, y or z of a vertex, counted from the middle */
  def place(vertex: Int, axis: Int): Float = numbers(vertex * Sheet.stride + axis)

  /** the number of a new vertex at a place of the world */
  def vertex(x: Double, y: Double, z: Double, normal: Pga3dVector, u: Double, v: Double, color: LinearColor, alpha: Double = 1): Int = {
    if ((vertexCount + 1) * Sheet.stride > numbers.length) numbers = java.util.Arrays.copyOf(numbers, numbers.length * 2).nn
    val i = vertexCount * Sheet.stride
    numbers(i) = (x - middleX).toFloat
    numbers(i + 1) = y.toFloat
    numbers(i + 2) = (z - middleZ).toFloat
    numbers(i + 3) = normal.x.toFloat
    numbers(i + 4) = normal.y.toFloat
    numbers(i + 5) = normal.z.toFloat
    numbers(i + 6) = u.toFloat
    numbers(i + 7) = v.toFloat
    numbers(i + 8) = color.r.toFloat
    numbers(i + 9) = color.g.toFloat
    numbers(i + 10) = color.b.toFloat
    numbers(i + 11) = alpha.toFloat
    vertexCount += 1
    vertexCount - 1
  }

  /** counterclockwise for who sees it */
  def triangle(a: Int, b: Int, c: Int): Unit = {
    if (cornerCount + 3 > corners.length) corners = java.util.Arrays.copyOf(corners, corners.length * 2).nn
    corners(cornerCount) = a
    corners(cornerCount + 1) = b
    corners(cornerCount + 2) = c
    cornerCount += 3
  }

  /** a flat face of four corners, or two at one place */
  def quad(a: Pga3dPoint, b: Pga3dPoint, c: Pga3dPoint, d: Pga3dPoint, u: Double, v: Double, color: LinearColor, alpha: Double = 1): Unit = {
    val normal = Pga3dVector.crossRightHanded(c - a, d - b)
    val size = normal.norm
    if (size > 1e-9) {
      val unit = normal * (1 / size)
      val first = vertex(a.x, a.y, a.z, unit, u, v, color, alpha)
      vertex(b.x, b.y, b.z, unit, u, v, color, alpha)
      vertex(c.x, c.y, c.z, unit, u, v, color, alpha)
      vertex(d.x, d.y, d.z, unit, u, v, color, alpha)
      triangle(first, first + 1, first + 2)
      triangle(first, first + 2, first + 3)
    }
  }

  def mesh(name: String)(using Arena): Mesh = {
    val (positions, surface, colors) = (PositionStream.allocate(vertexCount), SurfaceStream.allocate(vertexCount), ColorStream.allocate(vertexCount))
    for (vertex <- FastRange(vertexCount)) {
      val i = vertex * Sheet.stride
      positions(vertex) = Pga3dPoint(numbers(i), numbers(i + 1), numbers(i + 2))
      surface.setNormal(vertex, numbers(i + 3), numbers(i + 4), numbers(i + 5))
      surface.setUv(vertex, numbers(i + 6), numbers(i + 7))
      colors.set(vertex, LinearColor(numbers(i + 8), numbers(i + 9), numbers(i + 10)), numbers(i + 11))
    }
    val indices = IndexStream.allocate(cornerCount, vertexCount)
    for (i <- FastRange(cornerCount)) indices(i) = corners(i)
    new Mesh(name, positions, surface, hasTangents = false, colors, indices, ArraySeq(MeshLod(0, cornerCount, error = 0)))
  }

  /** Its triangles by what their ground is made of, for materials that know nothing of our numbers: uv are metres on the ground, or along a wall and up. */
  def partsByCover(name: String, material: GroundCover => Material)(using Arena): ArraySeq[MeshPart] = {
    val byCover = Array.fill(GroundCover.values.length)(new Sheet(0, 0))
    val copies = new Array[Int](vertexCount)
    java.util.Arrays.fill(copies, -1)

    def copied(vertex: Int, to: Sheet): Int = {
      if (copies(vertex) < 0) {
        val i = vertex * Sheet.stride
        val normal = Pga3dVector(numbers(i + 3), numbers(i + 4), numbers(i + 5))
        val (x, y, z) = (numbers(i).toDouble, numbers(i + 1).toDouble, numbers(i + 2).toDouble)
        val (u, v) = if (normal.y > 0.5) (x, z) else (x * normal.z - z * normal.x, y)
        copies(vertex) = to.vertex(x, y, z, normal, u, v, LinearColor(numbers(i + 8), numbers(i + 9), numbers(i + 10)))
      }
      copies(vertex)
    }

    for (triangle <- FastRange(triangles)) {
      val i = 3 * triangle
      val to = byCover(numbers(corners(i) * Sheet.stride + 6).toInt)
      to.triangle(copied(corners(i), to), copied(corners(i + 1), to), copied(corners(i + 2), to))
    }
    ArraySeq.from(GroundCover.values).flatMap(cover => byCover(cover.ordinal).parts(s"$name ${cover.toString.toLowerCase}", material(cover)))
  }

  /** one, or none for a sheet without triangles */
  def parts(name: String, material: Material)(using Arena): ArraySeq[MeshPart] =
    if (isEmpty) ArraySeq.empty else ArraySeq(MeshPart(mesh(name), material, limits = LodLimits(most = 1)))
}


private object Sheet {
  inline val stride = 12
}
