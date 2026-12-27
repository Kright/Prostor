package me.kright.prostor.importer.leaves

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.{MeshoptCalls, WideIndices}
import me.kright.prostor.model.Mesh

import java.lang.foreign.Arena
import scala.util.Using

/** Where triangles meet in one place, the native tools compare each with each: a million of them, in a file made to harm, take hours. */
object CrowdedPlaces {
  // Ryzen 5950X, the slowest of the tools, simplification of vertices that differ in one place
  private val nsOfPair = 19.0

  def areIn(mesh: Mesh): Boolean =
    nsOfPair * pairs(mesh) > 2e9 + 1000.0 * mesh.lods.iterator.map(_.indexCount.toDouble).sum

  /** the sum of squares of the numbers of corners in each place, in each version */
  private def pairs(mesh: Mesh): Double =
    Using.resource(Arena.ofConfined()) { scratch =>
      val firstInPlace = WideIndices.allocate(mesh.positions.size)(using scratch)
      MeshoptCalls.generatePositionRemap(firstInPlace, mesh.positions)

      val corners = new Array[Int](mesh.positions.size)
      var sum = 0.0
      for (range <- mesh.lods) {
        java.util.Arrays.fill(corners, 0)
        for (i <- FastRange(range.indexCount)) {
          val place = firstInPlace(mesh.indices(range.firstIndex + i))
          sum += 2.0 * corners(place) + 1
          corners(place) += 1
        }
      }
      sum
    }
}
