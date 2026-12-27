package me.kright.prostor.scene

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.model.{Mesh, TexelImage}
import me.kright.prostor.scene.gpu.{PooledStreams, ShownImages}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Other versions of meshes and other levels of images of a loaded model, finer or coarser, copied and not drawn yet: [[Scene.loadLevels]]. They are drawn after
 * [[Scene.change]], or else closed, on any thread. */
final class SceneLevels private[scene](private[scene] val model: SceneModel, meshes: ArraySeq[(of: Mesh, now: Mesh)], images: ArraySeq[TexelImage]) extends AutoCloseable {
  private val tables = model.tables
  private val scope = new CloseableScope
  /** those that nobody draws yet */
  private val copied = mutable.LinkedHashMap[PooledMesh, PooledStreams]()
  private var isClosed = false
  private val contents = images.map(ShownImages.contentOf).toSet

  scope.closeOnFailure {
    scope.onClose(copied.values.foreach(tables.geometry.forget))
    for (mesh <- meshes) {
      val pooled = model.pooled(mesh.of)
      if (copied.contains(pooled)) throw new IllegalArgumentException(s"${mesh.of} is given twice")
      if (!isOfSame(mesh.of, mesh.now)) throw new IllegalArgumentException(s"${mesh.now} is no part of ${mesh.of}: its versions, its size or its streams are others")
      copied(pooled) = tables.geometry.copyStreams(mesh.now)
    }
    images.foreach(tables.materials.takeImage(_, scope))
  }

  /** [[SceneModel.hasPieces]], once they are drawn */
  private[scene] def hasPieces: Boolean = copied.valuesIterator.exists(_.mostMeshlets >= tables.leastMeshlets)

  /** nothing if the model is closed by now */
  private[scene] def show(): Unit = {
    if (isClosed) throw new IllegalStateException(s"levels of $model are drawn already, or closed")
    if (!model.isClosed) {
      images.foreach(model.images.show)
      model.materials.filter(hasOneOf(contents, _)).foreach(tables.materials.refresh)
      for ((mesh, streams) <- copied) tables.geometry.replace(mesh, streams)
      tables.objects.remesh(copied.keySet, if (copied.keysIterator.exists(tables.geometry.isShared)) null else model)
      copied.clear()
    }
    close()
  }

  override def close(): Unit = if (!isClosed) {
    isClosed = true
    if (!tables.isClosed) scope.close()
  }

  /** What stays when versions come and go: numbers of versions, spheres for the culling, and buckets. */
  private def isOfSame(of: Mesh, now: Mesh): Boolean =
    now.firstLod + now.lods.size == of.firstLod + of.lods.size && now.sphere == of.sphere && now.indices.wide == of.indices.wide &&
      now.hasTangents == of.hasTangents && (now.colors == null) == (of.colors == null) && of.bones == null && now.bones == null

  private def hasOneOf(contents: Set[String], material: SceneMaterial): Boolean = contents.exists(ShownImages.usesOf(material.value, _) > 0)
}
