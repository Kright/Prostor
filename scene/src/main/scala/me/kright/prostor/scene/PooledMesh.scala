package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.model.{Mesh, MeshLod}
import me.kright.prostor.scene.bones.BentMesh
import me.kright.prostor.scene.cull.MeshletBatch
import me.kright.prostor.scene.gpu.PooledStreams

import scala.collection.immutable.ArraySeq

/** A mesh in a [[GeometryPool]], given back there. Its versions have their numbers for its whole life, whichever of them are there.
 *
 * @param mesh as it was loaded first; its streams may be closed by now */
final class PooledMesh private[scene](val mesh: Mesh, firstStreams: PooledStreams, pool: GeometryPool) extends AutoCloseable {
  /** changed by [[GeometryPool.replace]] */
  private[scene] var streams = firstStreams
  /** its [[LodVersion]]s went through [[GeometryPool.recordChanges]] */
  private[scene] var isRewritten = false
  /** some of its streams have had meshlets */
  private[scene] var isCut = firstStreams.mostMeshlets > 0
  /** the chain of its [[LodVersion]]s, one for each lod and the end; after it chains of one version, see [[chainOf]] */
  val firstVersion: Int = firstStreams.ranges.firstVersion
  /** those that are not there too */
  val lodCount: Int = firstStreams.lodCount
  /** null for a mesh that has none, and set once */
  private[scene] var bent: BentMesh | Null = null
  /** it is of a [[LiveMesh]] or a [[BentMesh]], for its whole life */
  private[scene] var isLive = false
  /** grows with every list that writes its vertices, of one that [[mayChange]] */
  var vertexChanges = 0L
  /** the radius that the errors of its [[LodVersion]]s are shares of */
  private[scene] var measuredRadius = mesh.sphere.r
  /** one, in place, for that of a [[LiveMesh]] changes every frame */
  private val spheres = FlatArray.from(ArraySeq(mesh.sphere))

  /** lists may write its vertices while it is drawn */
  def mayChange: Boolean = isLive

  /** where its first vertex is */
  def firstVertex: Int = streams.ranges.firstVertex

  def vertexCount: Int = streams.mesh.positions.size

  /** among those of its width */
  def firstIndex: Int = streams.firstIndex

  /** from the number of a vertex to that of its colour, or [[ObjectExtra.noColors]] */
  def colorShift: Int = streams.colorShift

  /** the finest version that is there: it is drawn for the finer ones too */
  def firstLod: Int = streams.mesh.firstLod

  /** what is drawn for this version, its indices counted from [[firstIndex]] */
  def lod(version: Int): MeshLod = streams.lod(version)

  /** that an object goes by at most, whichever version is chosen
   *
   * @param least pieces of a version that is not drawn whole */
  private[scene] def mostBatches(least: Int): Int = if (streams.mostMeshlets < least) 0 else MeshletBatch.countFor(streams.mostMeshlets)

  /** around the vertices that are drawn */
  def sphere: Pga3dSphere = spheres(0)

  private[scene] def sphere_=(around: Pga3dSphere): Unit = spheres(0) = around

  /** the chain of this version alone, of the last one if there are fewer */
  def chainOf(version: Int): Int = {
    val last = lodCount - 1
    firstVersion + (if (version >= last) last else last + 2 + 2 * version)
  }

  /** which of the lods of the mesh `version` is, in the chain of all or in one of its own; -1 for the end of a chain */
  def lodOf(version: Int): Int = PooledMesh.lodOf(version - firstVersion, lodCount)

  /** how many numbers of versions it has, its chains with their ends */
  private[scene] def versionCount: Int = PooledMesh.versionCountOf(lodCount)

  override def close(): Unit = pool.giveBack(this)
}


private[scene] object PooledMesh {
  /** the chain of all lods, and one for each but the last; an end for each chain */
  def versionCountOf(lods: Int): Int = lods + 1 + 2 * (lods - 1)

  /** of the record at `place` among those of a mesh, -1 for an end */
  def lodOf(place: Int, lods: Int): Int = {
    if (place < lods) place else if ((place - lods) % 2 == 1) (place - lods) / 2 else -1
  }
}
