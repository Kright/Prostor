package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.locationtech.jts.triangulate.polygon.PolygonTriangulator

import scala.collection.mutable.{ArrayBuffer, HashMap}

/** Cuts flat faces into triangles. */
private[region] object FaceTriangles {
  /** by its ears; without triangles that have no area, so there may be none at all */
  def of(corners: FlatArray[Pga3dPoint]): Array[Int] = {
    val n = corners.size
    var sum = Pga3dVector(0, 0, 0)
    for (i <- 1 until n - 1) sum = sum + Pga3dVector.crossRightHanded(corners(i) - corners(0), corners(i + 1) - corners(0))
    // seen along the axis it faces most, so that the face is a polygon of two coordinates
    val (x, y, z) = (Math.abs(sum.x), Math.abs(sum.y), Math.abs(sum.z))
    if (Math.max(x, Math.max(y, z)) < 1e-6) return Array.empty
    val across, along = new Array[Double](n)
    for (i <- 0 until n) {
      val corner = corners(i)
      if (y >= x && y >= z) {
        across(i) = corner.z * Math.signum(sum.y)
        along(i) = corner.x
      } else if (x >= z) {
        across(i) = corner.y * Math.signum(sum.x)
        along(i) = corner.z
      } else {
        across(i) = corner.x * Math.signum(sum.z)
        along(i) = corner.y
      }
    }

    def twiceArea(a: Int, b: Int, c: Int): Double = (across(b) - across(a)) * (along(c) - along(a)) - (along(b) - along(a)) * (across(c) - across(a))

    val left = ArrayBuffer.range(0, n)
    val triangles = ArrayBuffer[Int]()
    var tried = 0
    var i = 0
    while (left.length > 3 && tried <= left.length) {
      val at = i % left.length
      val (a, b, c) = (left((at + left.length - 1) % left.length), left(at), left((at + 1) % left.length))
      val area = twiceArea(a, b, c)
      val isEar = area > 1e-9 && !left.exists(p => p != a && p != b && p != c && twiceArea(a, b, p) >= -1e-12 && twiceArea(b, c, p) >= -1e-12 && twiceArea(c, a, p) >= -1e-12)
      if (isEar || Math.abs(area) <= 1e-9) {
        if (isEar) triangles ++= Array(a, b, c)
        left.remove(at)
        tried = 0
      } else {
        i += 1
        tried += 1
      }
    }
    // what is left of a face that crosses itself by a hair is a fan
    for (k <- 1 until left.length - 1 if twiceArea(left(0), left(k), left(k + 1)) > 1e-9) triangles ++= Array(left(0), left(k), left(k + 1))
    triangles.toArray
  }

  /** of a shape with its holes, its fronts up: the corners of all rings one after another */
  def ofLevel(shape: GroundShape): Array[Int] = {
    val numbers = HashMap[(Double, Double), Int]()
    var count = 0
    for (ring <- shape.rings; i <- 0 until ring.size) {
      numbers((ring(i).x, ring(i).z)) = count
      count += 1
    }
    val cut = PolygonTriangulator.triangulate(shape.toJts).nn
    val triangles = ArrayBuffer[Int]()
    for (i <- 0 until cut.getNumGeometries) {
      val at = cut.getGeometryN(i).nn.getCoordinates.nn
      val (a, b, c) = (at(0).nn, at(1).nn, at(2).nn)
      val isUp = (b.y - a.y) * (c.x - a.x) - (b.x - a.x) * (c.y - a.y) > 0
      for (corner <- if (isUp) Array(a, b, c) else Array(a, c, b)) triangles += numbers((corner.x, corner.y))
    }
    triangles.toArray
  }
}
