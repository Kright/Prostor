package me.kright.prostor.scene

import me.kright.prostor.model.{BoneStream, Mesh, MeshletStream, PositionStream, SurfaceStream}
import me.kright.prostor.scene.gpu.ObjectBounds

/** What a mesh takes in a [[GeometryPool]], or many of them together.
 *
 * @param words    of four bytes: an index of 32 bits, two of 16, a colour; eight for a meshlet that is kept
 * @param versions records: [[LodVersion]] */
final case class GeometrySize(vertices: Long, words: Long, versions: Long) derives CanEqual {
  def bytes: Long = vertices * GeometrySize.vertexBytes + words * GeometrySize.wordBytes + versions * GeometrySize.versionBytes

  /** for [[SceneLimits]] */
  def vertexShare: Double = vertices * GeometrySize.vertexBytes / (vertices * GeometrySize.vertexBytes + words * GeometrySize.wordBytes).toDouble

  def +(other: GeometrySize): GeometrySize = GeometrySize(vertices + other.vertices, words + other.words, versions + other.versions)

  def -(other: GeometrySize): GeometrySize = GeometrySize(vertices - other.vertices, words - other.words, versions - other.versions)

  /** in each of its numbers */
  def isWithin(room: GeometrySize): Boolean = vertices <= room.vertices && words <= room.words && versions <= room.versions

  override def toString: String = s"$vertices vertices, $words words of indices and colours, $versions records of versions"
}


object GeometrySize {
  /** a place and a surface */
  inline val vertexBytes = PositionStream.stride + SurfaceStream.stride
  inline val wordBytes = 4
  inline val versionBytes = 16

  val zero: GeometrySize = GeometrySize(0, 0, 0)

  /** of a scene; no buffer is longer than 2 GB then */
  val most: GeometrySize = GeometrySize(1 << 27, 1 << 29, ObjectBounds.firstVersion.largest + 1)

  def of(mesh: Mesh): GeometrySize = of(mesh.positions.size, mesh.indices.size, mesh.firstLod + mesh.lods.size, mesh.colors != null, mesh.indices.wide, mesh.bones != null)

  /** @param indices of the lods that are there
   *  @param lods    all, for each has its records of versions
   *  @param hasBones a mesh that bends keeps its vertices at rest too */
  def of(vertices: Int, indices: Int, lods: Int, hasColors: Boolean, isWide: Boolean, hasBones: Boolean = false): GeometrySize = {
    val ofColors = if (hasColors) vertices else 0
    val ofBones = if (hasBones) vertices.toLong * (BoneStream.stride / wordBytes) else 0L
    GeometrySize(if (hasBones) 2L * vertices else vertices, words = indexWords(indices, isWide) + ofColors + ofBones, versions = PooledMesh.versionCountOf(lods))
  }

  /** beside [[of]], in a scene that keeps the pieces of its meshes */
  def ofMeshlets(mesh: Mesh): GeometrySize = if (mesh.meshlets == null) zero else ofMeshlets(mesh.meshlets.pieces.size)

  def ofMeshlets(count: Int): GeometrySize = GeometrySize(0, words = count.toLong * (MeshletStream.stride / wordBytes), versions = 0)

  private[scene] def indexWords(indices: Int, isWide: Boolean): Long = if (isWide) indices else (indices + 1L) / 2
}
