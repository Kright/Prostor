package me.kright.prostor.bench.world

import me.kright.gametools.flatarray.{FlatArray, FlatBuffer}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Mesh, Uv}

import java.lang.foreign.Arena
import scala.collection.mutable.ArrayBuilder

/** Puts a mesh together of squares and of sheets. uv are metres. */
final class MeshSketch(name: String) {
  private val positions = FlatBuffer[Pga3dPoint]()
  private val normals = FlatBuffer[Pga3dVector]()
  private val uvs = FlatBuffer[Uv]()
  private val triangles = ArrayBuilder.ofInt()

  def isEmpty: Boolean = positions.size == 0

  /** its corners go counter-clockwise for who sees it; u along the first side */
  def quad(a: Pga3dPoint, b: Pga3dPoint, c: Pga3dPoint, d: Pga3dPoint, u: Double = 0, v: Double = 0): Unit = {
    val normal = Pga3dVector.crossRightHanded(b - a, d - a).normalizedByNorm
    val first = positions.size
    val (width, height) = ((b - a).norm, (d - a).norm)
    put(a, normal, Uv(u, v + height))
    put(b, normal, Uv(u + width, v + height))
    put(c, normal, Uv(u + width, v))
    put(d, normal, Uv(u, v))
    for (corner <- MeshSketch.ofQuad) triangles += first + corner
  }

  /** @param at places of a sheet of `columns` × `rows` squares, which is seen from where columns go to the right and rows go up */
  def sheet(columns: Int, rows: Int)(at: (Int, Int) => Pga3dPoint)(uv: (Int, Int) => Uv): Unit = {
    val first = positions.size
    for (j <- 0 to rows; i <- 0 to columns) {
      val right = at(i + 1, j) - at(i - 1, j)
      val up = at(i, j + 1) - at(i, j - 1)
      put(at(i, j), Pga3dVector.crossRightHanded(right, up), uv(i, j))
    }
    for (j <- 0 until rows; i <- 0 until columns) {
      val a = first + j * (columns + 1) + i
      val d = a + columns + 1
      triangles ++= Array(a, a + 1, d + 1, a, d + 1, d)
    }
  }

  def mesh(using Arena): Mesh = Mesh(name, FlatArray.from(positions), triangles.result(), FlatArray.from(uvs), FlatArray.from(normals))

  private def put(place: Pga3dPoint, normal: Pga3dVector, uv: Uv): Unit = {
    positions += place
    normals += (if (normal.norm > 1e-12) normal.normalizedByNorm else Pga3dVector(0, 1, 0))
    uvs += uv
  }
}


private object MeshSketch {
  val ofQuad: Array[Int] = Array(0, 1, 2, 0, 2, 3)
}
