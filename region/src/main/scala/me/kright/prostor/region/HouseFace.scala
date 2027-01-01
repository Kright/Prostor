package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/** A flat piece of a house, or of a dome nearly flat.
 *
 * @param edge      the edge of the outline that it belongs to, by the number of the point where it begins, holes after the outline; -1 for none
 * @param corners   counterclockwise for who sees it from outside, y in metres over the foot of the house
 * @param triangles numbers of corners, three each
 * @param normals   of the corners, null for a flat one */
final class HouseFace(val side: HouseSide, val edge: Int, val corners: FlatArray[Pga3dPoint], val triangles: Array[Int], val normals: FlatArray[Pga3dVector] | Null = null) {
  /** of unit length */
  lazy val normal: Pga3dVector = areaVector.normalizedByNorm

  /** m² */
  def area: Double = areaVector.norm

  /** along the normal, as long as the face has m² */
  def areaVector: Pga3dVector = {
    var sum = Pga3dVector(0, 0, 0)
    val from = corners(0)
    for (i <- 1 until corners.size - 1) sum = sum + Pga3dVector.crossRightHanded(corners(i) - from, corners(i + 1) - from)
    sum * 0.5
  }
}


object HouseFace {
  /** @return null for one without an area */
  def of(side: HouseSide, edge: Int, corners: Pga3dPoint*): HouseFace | Null = of(side, edge, FlatArray.from(corners))

  def of(side: HouseSide, edge: Int, corners: FlatArray[Pga3dPoint]): HouseFace | Null = {
    if (corners.size < 3) return null
    val triangles = FaceTriangles.of(corners)
    if (triangles.isEmpty) null else new HouseFace(side, edge, corners, triangles)
  }
}
