package me.kright.prostor.importer.leaves

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dTriangle
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.importer.{SimplifiedIndices, VertexGatherer, WideIndices}
import me.kright.prostor.model.Mesh

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/**
 * Versions of foliage beyond the last one that a simplifier gives, by [[LeafThinner]]: every triangle left is a leaf by itself. The leaves that
 * change get vertices of their own after those of the mesh.
 */
final class FoliageBuilder(mesh: Mesh, last: SimplifiedIndices, material: LeafMaterial) {
  private val shown = ShownTriangles(mesh, last.indices)
  // of those with area
  private val numbers = Array.range(0, shown.triangles.size).filter(shown.triangles(_).area > 0.0)
  private val thinned = thin()

  /** the mesh with all vertices that `versions` need; those it had keep their numbers */
  def vertices(using Arena): Mesh = if (thinned.isEmpty) mesh else grownMesh()

  /** those after `last` */
  def versions(using Arena): ArraySeq[SimplifiedIndices] = {
    var next = mesh.positions.size
    thinned.map { leaves =>
      val indices = WideIndices.allocate(3 * leaves.size)
      for (leaf <- FastRange(leaves.size); corner <- FastRange(3)) {
        val place = 3 * leaf + (if (leaves.isTurned(leaf)) 2 - corner else corner)
        indices(place) = if (leaves.isGrown(leaf)) next + corner else last.indices(3 * numbers(leaves.sources(leaf)) + corner)
        if (corner == 2 && leaves.isGrown(leaf)) next += 3
      }
      SimplifiedIndices(indices, Math.hypot(last.error, leaves.moved))
    }
  }

  private def thin(): ArraySeq[ThinnedLeaves] = {
    val triangles = FlatArray[Pga3dTriangle](numbers.length)
    val normals = FlatArray[Pga3dVector](numbers.length)
    for (i <- FastRange(numbers.length)) {
      triangles(i) = shown.triangles(numbers(i))
      normals(i) = shown.point(numbers(i), 1.0 / 3, 1.0 / 3).normal
    }
    LeafThinner(LeafCloud(triangles, normals, material.opacityOf(shown), material.isTwoSided))
      .versions(farthest = FoliageBuilder.largestMoveToRadius * mesh.sphere.r, fewest = FoliageBuilder.fewestLeaves)
  }

  private def grownMesh()(using Arena): Mesh = {
    val count = mesh.positions.size + 3 * thinned.iterator.map(_.isGrown.count(identity)).sum
    val gatherer = VertexGatherer(mesh, count)
    for (vertex <- FastRange(mesh.positions.size)) gatherer.copy(vertex, vertex)
    var next = mesh.positions.size
    for (leaves <- thinned; leaf <- leaves.isGrown.indices; if leaves.isGrown(leaf); corner <- FastRange(3)) {
      gatherer.copy(from = last.indices(3 * numbers(leaves.sources(leaf)) + corner), to = next)
      gatherer.positions(next) = leaves.triangles(leaf).vertices(corner)
      next += 1
    }
    gatherer.toMesh(mesh.indices, mesh.lods)
  }
}

object FoliageBuilder {
  /** farther than for a body: a crown that thin is a few pixels wide, and there is nothing to fall apart */
  inline val largestMoveToRadius = 0.18
  inline val fewestLeaves = 32
}
