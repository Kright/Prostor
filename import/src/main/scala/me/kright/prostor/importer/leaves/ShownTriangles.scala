package me.kright.prostor.importer.leaves

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dTriangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{IndexStream, Mesh, MeshLod}

import scala.collection.immutable.ArraySeq

/** The triangles of one version of a mesh with what they show. */
final class ShownTriangles(val mesh: Mesh, val indices: IndexStream) {
  val triangles: FlatArray[Pga3dTriangle] =
    new Mesh(mesh.name, mesh.positions, mesh.surface, mesh.hasTangents, mesh.colors, indices, ArraySeq(MeshLod(0, indices.size, error = 0.0)))
      .triangles(lod = 0)

  val area: Double = sumOfAreas()

  /** metres of the surface for 1 of uv, over all triangles; 0 if uv has no area, then it is not compared */
  lazy val metresPerUv: Double = {
    var areaOfUv = 0.0
    for (t <- FastRange(triangles.size)) {
      val a = indices(3 * t)
      val b = indices(3 * t + 1)
      val c = indices(3 * t + 2)
      val surface = mesh.surface
      areaOfUv += 0.5 * Math.abs(
        (surface.u(b) - surface.u(a)) * (surface.v(c) - surface.v(a)) - (surface.u(c) - surface.u(a)) * (surface.v(b) - surface.v(a)))
    }
    if (areaOfUv > 0.0) Math.sqrt(area / areaOfUv) else 0.0
  }

  /** @param b share of the second corner, `c` of the third */
  def point(triangle: Int, b: Double, c: Double): ShownPoint =
    ShownPoint(triangles(triangle).getInterpolatedPoint(b, c), normal(triangle, b, c), u(triangle, b, c), v(triangle, b, c),
      triangles(triangle).area)

  /**
   * How far, in metres, the triangle is from showing the point: at its nearest place, squared.
   *
   * To the distance comes what is drawn there: the way the texture has moved, and the way the edges of the triangle would move, were it turned about
   * its middle to the normal of the point. Both are no more than the width of the triangle: where that is a pixel, nobody sees what is inside.
   */
  def differenceSquare(triangle: Int, point: ShownPoint, metresPerUv: Double): Double = {
    val place = triangles(triangle).getNearestPoint(point.place)
    val distanceSquare = (place - point.place).normSquare
    val width = widthOf(triangle)
    if (width == 0.0) return distanceSquare

    val (b, c) = triangles(triangle).getInterpolationFactors(place)
    val turned = 0.5 * width * (normal(triangle, b, c) - point.normal).norm
    val moved = if (metresPerUv > 0.0) metresPerUv * Math.hypot(u(triangle, b, c) - point.u, v(triangle, b, c) - point.v) else 0.0
    distanceSquare + Math.min(width * width, turned * turned + moved * moved)
  }

  /** a method, for the JIT leaves a long loop of a constructor in the interpreter */
  private def sumOfAreas(): Double = {
    var sum = 0.0
    triangles.foreachWithIndex((triangle, _) => sum += triangle.area)
    sum
  }

  private def widthOf(triangle: Int): Double = {
    val t = triangles(triangle)
    val longestSquare = Math.max(t.ab.normSquare, Math.max(t.ac.normSquare, t.bc.normSquare))
    if (longestSquare > 0.0) 2 * t.area / Math.sqrt(longestSquare) else 0.0
  }

  private def normal(triangle: Int, b: Double, c: Double): Pga3dVector = {
    val surface = mesh.surface
    val sum = surface.normal(indices(3 * triangle)) * (1 - b - c) + surface.normal(indices(3 * triangle + 1)) * b +
      surface.normal(indices(3 * triangle + 2)) * c
    val length = sum.norm
    if (length > 0.0) sum / length else sum
  }

  private def u(triangle: Int, b: Double, c: Double): Double = {
    val surface = mesh.surface
    surface.u(indices(3 * triangle)) * (1 - b - c) + surface.u(indices(3 * triangle + 1)) * b + surface.u(indices(3 * triangle + 2)) * c
  }

  private def v(triangle: Int, b: Double, c: Double): Double = {
    val surface = mesh.surface
    surface.v(indices(3 * triangle)) * (1 - b - c) + surface.v(indices(3 * triangle + 1)) * b + surface.v(indices(3 * triangle + 2)) * c
  }
}
