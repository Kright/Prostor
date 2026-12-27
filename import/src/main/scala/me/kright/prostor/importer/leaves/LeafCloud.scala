package me.kright.prostor.importer.leaves

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dTriangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/**
 * Triangles of foliage, each a leaf of its own.
 *
 * @param triangles none without area
 * @param normals   what lights each of them, of unit length
 * @param opacity   which share of a leaf is there
 */
final class LeafCloud(val triangles: FlatArray[Pga3dTriangle], val normals: FlatArray[Pga3dVector], val opacity: Double, val isTwoSided: Boolean) {
  val size: Int = triangles.size

  val centers: FlatArray[Pga3dPoint] = FlatArray[Pga3dPoint](size)

  val areas: Array[Double] = new Array[Double](size)

  /** across each triangle, of unit length */
  val facings: FlatArray[Pga3dVector] = FlatArray[Pga3dVector](size)

  triangles.foreachWithIndex { (triangle, i) =>
    centers(i) = triangle.center
    areas(i) = triangle.area
    facings(i) = Pga3dVector.crossRightHanded(triangle.ab, triangle.ac).normalizedByNorm
  }
}
