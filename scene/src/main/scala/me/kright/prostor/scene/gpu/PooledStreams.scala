package me.kright.prostor.scene.gpu

import me.kright.prostor.model.{Mesh, MeshLod, MeshletStream}
import me.kright.prostor.scene.{GeometrySize, LodVersion, VersionMeshlets, given}

/** Vertices and indices of a mesh in a [[GeometryPool]]: of all its versions or of the coarse ones.
 *
 * @param mesh       of what is copied; its streams may be closed by now
 * @param firstIndex among those of its width; the indices count from its first vertex
 * @param colorShift from the number of a vertex to that of its colour, or [[ObjectExtra.noColors]]
 * @param firstBone  the word where its `BoneStream` begins; says nothing of a mesh without
 * @param firstMeshlet the word where its `MeshletStream` begins, or [[PooledStreams.noMeshlets]] */
private[scene] final class PooledStreams(val mesh: Mesh, val ranges: GeometryRanges, val firstIndex: Int, val colorShift: Int, val firstBone: Int, firstMeshlet: Int) {
  def lodCount: Int = mesh.firstLod + mesh.lods.size

  /** what is drawn for this version: the finest one that is there, if it is not */
  def lod(version: Int): MeshLod = mesh.lods(Math.max(version - mesh.firstLod, 0))

  def errorOf(version: Int): Double = {
    val missing = mesh.missing
    if (missing != null && version < missing.errors.size) missing.errors(version) else lod(version).error
  }

  /** @param radius of the vertices that are drawn */
  def record(version: Int, radius: Double): LodVersion = {
    val drawn = lod(version)
    LodVersion(errorShare(errorOf(version), radius), firstIndex + drawn.firstIndex, drawn.indexCount, vertexOffset = ranges.firstVertex)
  }

  /** those of what is drawn for this version */
  def meshlets(version: Int): VersionMeshlets = if (firstMeshlet == PooledStreams.noMeshlets) VersionMeshlets.none else {
    val own = mesh.meshlets.nn
    val drawn = Math.max(version - mesh.firstLod, 0)
    VersionMeshlets(firstMeshlet + own.first(drawn) * PooledStreams.wordsOfMeshlet, own.count(drawn))
  }

  /** of a version */
  val mostMeshlets: Int = if (firstMeshlet == PooledStreams.noMeshlets) 0 else mesh.lods.indices.map(mesh.meshlets.nn.count).max

  /** 0 for the first version of a mesh that is a point, too */
  private def errorShare(error: Double, radius: Double): Float = if (error == 0) 0f else (error / radius).toFloat
}


private[scene] object PooledStreams {
  inline val noMeshlets = -1
  inline val wordsOfMeshlet = MeshletStream.stride / GeometrySize.wordBytes
}
