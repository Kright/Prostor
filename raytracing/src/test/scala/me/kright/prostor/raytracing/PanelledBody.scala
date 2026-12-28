package me.kright.prostor.raytracing

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq

/** A bulging body of a car, 4.4 m long, of many panels that are a node with a mesh each, and under each of them a sheet 8 mm deeper. */
object PanelledBody {
  private val around = 10
  private val along = 10

  /** @param dents how deep, metres: coarse versions lie over them */
  def apply(paint: Material, sheet: Material, cells: Int = 24, dents: Double = 0)(using Arena): Model = {
    val panels = for (i <- 0 until around; k <- 0 until along; (material, depth) <- Seq(paint -> 0.0, sheet -> 0.008)) yield {
      Node(s"$i $k $depth", parts = ArraySeq(MeshPart(panel(i, k, depth, cells, dents), material)))
    }
    ModelImport.prepare(new Model(Node("body", children = panels.to(ArraySeq)), ArraySeq.empty), ForkJoinPool.commonPool, ImportSettings(compress = false))
  }

  private def place(u: Double, v: Double, depth: Double): Pga3dPoint = {
    def bent(x: Double): Double = Math.signum(x) * Math.pow(Math.abs(x), 0.6)
    val (a, b) = (2 * Math.PI * u, Math.PI * v)
    Pga3dPoint((0.9 - depth) * bent(Math.cos(a)) * bent(Math.sin(b)), (0.6 - depth) * bent(Math.sin(a)) * bent(Math.sin(b)), (2.2 - depth) * -bent(Math.cos(b)))
  }

  private def panel(i: Int, k: Int, depth: Double, cells: Int, dents: Double)(using Arena): Mesh = {
    def at(u: Double, v: Double): Pga3dPoint = place(u, v, depth + dents * Math.pow(Math.sin(4 * Math.PI * around * u) * Math.sin(4 * Math.PI * along * v), 2))
    def u(c: Int): Double = (i + c.toDouble / cells) / around
    def v(r: Int): Double = 0.03 + 0.94 * (k + r.toDouble / cells) / along
    val points = ArraySeq.tabulate((cells + 1) * (cells + 1))(n => (u(n % (cells + 1)), v(n / (cells + 1))))
    val h = 1e-4
    val normals = points.map { (u, v) =>
      Pga3dVector.crossRightHanded(at(u + h, v) - at(u - h, v), at(u, v + h) - at(u, v - h)).normalizedByNorm
    }
    val triangles = Array.tabulate(cells * cells) { cell =>
      val corner = cell / cells * (cells + 1) + cell % cells
      Array(corner, corner + 1, corner + cells + 2, corner, corner + cells + 2, corner + cells + 1)
    }.flatten
    Mesh(s"panel $i $k ${if (depth == 0) "outer" else "inner"}", FlatArray.from(points.map((u, v) => at(u, v))), triangles, normals = FlatArray.from(normals))
  }
}
