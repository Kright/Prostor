package me.kright.prostor.model

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

object TestMeshes {
  /** one square metre of waves, `cells`² × 2 triangles, fronts up */
  def waves(cells: Int)(using Arena): Mesh = {
    val side = cells + 1
    val points = FlatArray.from(Iterator.tabulate(side * side) { i =>
      val x = (i % side).toDouble / cells
      val z = (i / side).toDouble / cells
      Pga3dPoint(x, 0.1 * Math.sin(5 * x) * Math.cos(4 * z), z)
    })
    val uvs = FlatArray.from(Iterator.tabulate(side * side)(i => Uv(points(i).x, points(i).z)))
    val triangles = Array.tabulate(cells * cells) { cell =>
      val corner = cell / cells * side + cell % cells
      Array(corner, corner + side, corner + side + 1, corner, corner + side + 1, corner + 1)
    }.flatten
    Mesh("waves", points, triangles, uvs)
  }

  /** one triangle whose parts can be spoilt */
  def triangle(name: String = "spoilt",
               positions: Arena ?=> PositionStream = corners,
               surface: Arena ?=> SurfaceStream = SurfaceStream.allocate(3),
               colors: Arena ?=> ColorStream | Null = null,
               indices: Arena ?=> IndexStream = indices(0, 1, 2),
               lods: ArraySeq[MeshLod] = ArraySeq(MeshLod(0, 3, 0.0)))(using Arena): Mesh =
    new Mesh(name, positions, surface, hasTangents = false, colors, indices, lods)

  def corners(using Arena): PositionStream = {
    val result = PositionStream.allocate(3)
    result.set(1, 0, 0, 1)
    result.set(2, 1, 0, 0)
    result
  }

  def indices(vertices: Int*)(using Arena): IndexStream = {
    val result = IndexStream.allocate(vertices.size, vertexCount = 3)
    for (i <- vertices.indices) {
      result(i) = vertices(i)
    }
    result
  }
}
