package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.{IndexStream, Mesh}

import java.lang.foreign.Arena
import scala.util.Using

/** Triangles that hang together: they share a place, be it by vertices that differ. */
final class LoosePieces(mesh: Mesh, indices: IndexStream) {
  /** for each triangle the number of its piece, by the first triangles of the pieces */
  val ofTriangle: Array[Int] = new Array[Int](indices.size / 3)

  val count: Int = {
    val roots = joinedPlaces()
    val numbers = Array.fill(roots.length)(-1)
    var found = 0
    for (triangle <- ofTriangle.indices) {
      val root = rootOf(roots, indices(3 * triangle))
      if (numbers(root) < 0) {
        numbers(root) = found
        found += 1
      }
      ofTriangle(triangle) = numbers(root)
    }
    found
  }

  private def joinedPlaces(): Array[Int] =
    Using.resource(Arena.ofConfined()) { scratch =>
      val firstInPlace = WideIndices.allocate(mesh.positions.size)(using scratch)
      MeshoptCalls.generatePositionRemap(firstInPlace, mesh.positions)
      val roots = Array.tabulate(mesh.positions.size)(firstInPlace(_))
      for (triangle <- ofTriangle.indices) {
        val a = rootOf(roots, indices(3 * triangle))
        val b = rootOf(roots, indices(3 * triangle + 1))
        roots(Math.max(a, b)) = Math.min(a, b)
        val ab = Math.min(a, b)
        val c = rootOf(roots, indices(3 * triangle + 2))
        roots(Math.max(ab, c)) = Math.min(ab, c)
      }
      roots
    }

  private def rootOf(roots: Array[Int], vertex: Int): Int = {
    var root = vertex
    while (roots(root) != root) {
      roots(root) = roots(roots(root))
      root = roots(root)
    }
    root
  }
}
