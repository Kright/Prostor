package me.kright.prostor.importer.cache

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dSphere}
import me.kright.prostor.importer.given
import me.kright.prostor.model.{IndexStream, Mesh, MeshLod, MissingVersions, SeenArea}

import scala.collection.immutable.ArraySeq

/** What a [[PackedModel]] tells of a mesh before its streams.
 *
 * @param vertexCounts of each version: how many of the first vertices it and all coarser ones read; of version 0 it is all
 * @param sphere       of the whole mesh, for who has only its coarse versions
 * @param seenArea     the same
 * @param scale        the largest that the model draws it at, 0 if it does not
 * @param isWhole      it is always read whole */
final case class PackedMesh(name: String, hasTangents: Boolean, hasColors: Boolean, hasWideIndices: Boolean, lods: ArraySeq[MeshLod],
                            vertexCounts: ArraySeq[Int], box: Pga3dAABB, sphere: Pga3dSphere,
                            seenArea: SeenArea, scale: Double, isWhole: Boolean) derives PackedCodec {
  require(lods.nonEmpty && lods.size == vertexCounts.size, s"mesh '$name' has ${lods.size} lods and ${vertexCounts.size} counts of vertices")
  for (lod <- lods.indices) {
    require(vertexCounts(lod) >= firstVertexOf(lod) && vertexCounts(lod) > 0, s"mesh '$name': its versions have $vertexCounts vertices")
    require(lods(lod).indexCount > 0 && lods(lod).firstIndex == (if (lod == 0) 0 else lods(lod - 1).firstIndex + lods(lod - 1).indexCount),
      s"mesh '$name': its versions do not lie one after another, $lods")
  }

  def vertexCount: Int = vertexCounts(0)

  def indexCount: Int = indexCountFrom(0)

  /** of a version and all coarser ones */
  def indexCountFrom(lod: Int): Int = lods.last.firstIndex + lods.last.indexCount - lods(lod).firstIndex

  /** the coarsest version that errs by less than the grain where it is drawn the largest
   *
   * @param grain metres, 0 for the finest one */
  def lodFor(grain: Double): Int = {
    var lod = 0
    if (!isWhole && scale > 0) while (lod + 1 < lods.size && lods(lod + 1).error * scale < grain) lod += 1
    lod
  }

  /** what the versions from `lod` on do not tell; null if they are all */
  def missingBefore(lod: Int): MissingVersions | Null =
    if (lod == 0) null else MissingVersions(lods.take(lod).map(_.error), box, sphere, seenArea)

  /** the first that no coarser version has */
  def firstVertexOf(lod: Int): Int = if (lod == lods.size - 1) 0 else vertexCounts(lod + 1)
}

object PackedMesh {
  def apply(mesh: Mesh, scale: Double, isWhole: Boolean): PackedMesh = {
    val used = mesh.lods.map(lod => lastVertex(mesh.indices, lod) + 1).updated(0, mesh.positions.size)
    PackedMesh(mesh.name, mesh.hasTangents, hasColors = mesh.colors != null, mesh.indices.wide, mesh.lods, used.scanRight(0)(Math.max).init, mesh.box, mesh.sphere, SeenArea.of(mesh), scale, isWhole)
  }

  private def lastVertex(indices: IndexStream, lod: MeshLod): Int = {
    var last = 0
    for (i <- FastRange(lod.indexCount)) last = Math.max(last, indices(lod.firstIndex + i))
    last
  }
}
