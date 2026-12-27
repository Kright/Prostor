package me.kright.prostor.loading

import me.kright.prostor.importer.{ImportSettings, ModelCache, ModelSource, PackedModel}
import me.kright.prostor.importer.cache.PackedLevels
import me.kright.prostor.model.{Mesh, MeshUse, ModelException}
import me.kright.prostor.scene.{GeometrySize, Scene, SceneLevels, SceneModel}
import me.kright.prostor.vulkan.VulkanDevice

import java.io.IOException
import java.lang.foreign.Arena
import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A prepared file whose model stands in a scene as fine as was asked for, finer and coarser again: for a program that streams. [[show]] and
 * [[close]] are for the thread that changes the scene, all else for any. Closed before the scene; what stands of it leaves with it. */
final class LeveledModel private(packed: PackedModel, cache: ModelCache, scene: Scene, executor: Executor) extends StreamedModel {
  /** what a call of [[prepare]] has made: a model for the first time, then levels of it */
  private final case class Prepared(grain: Double, levels: PackedLevels, meshes: ArraySeq[Mesh], made: SceneModel | SceneLevels | Unchanged.type)

  /** the levels are those that are shown */
  private object Unchanged

  /** held while a file is read, so one call goes after another */
  private val reading = new Object
  // the rest under the lock of this
  private var callCount = 0
  private var ready: Prepared | Null = null
  private var shown: Prepared | Null = null
  private var ofScene: SceneModel | Null = null
  private var isClosed = false
  private lazy val ofDrawn: (materials: Int, objects: Int) = {
    val drawn = packed.head.nodes.map(node => (parts = node.parts.filter(_.use == MeshUse.Drawn), count = if (node.copies == null) 1 else node.copies.size))
    (materials = drawn.flatMap(_.parts.map(_.material)).distinct.size, objects = drawn.map(node => node.parts.size * node.count).sum)
  }

  /** to be added to the scene; null before the first [[show]] that finds something. The same from then on, its nodes and materials too */
  override def model: SceneModel | Null = synchronized(ofScene)

  /** what is shown, metres; infinite before there is a [[model]] */
  def grain: Double = synchronized {
    val now = shown
    if (now == null) Double.PositiveInfinity else now.grain
  }

  /** What [[prepare]] for this grain would bring, and what would go after its [[show]]; nothing of both if it changes nothing. It reads no file, and counts images of parts that are not
   * drawn too. */
  override def costOf(grain: Double): LevelCost = {
    val after = packed.levelsFor(grain)
    val (before, model) = synchronized((shown, ofScene))
    if (before == null || model == null) LevelCost(comes = sizeOf(after, _ => true, _ => true, isFirst = true)((content, count) => !scene.hasImage(content, count)), goes = SceneSize.zero)
    else {
      val isOtherMesh = (i: Int) => before.levels.lods(i) != after.lods(i)
      val isOtherImage = (i: Int) => before.levels.levels(i) != after.levels(i)
      LevelCost(
        comes = sizeOf(after, isOtherMesh, isOtherImage)((content, count) => !scene.hasImage(content, count)),
        goes = sizeOf(before.levels, isOtherMesh, isOtherImage)((content, count) => !model.isShared(content, count)))
    }
  }

  /** Reads what this grain needs and the last one has not, checks it and copies it to the card; [[show]] makes it seen. The last call counts: what was prepared before and not shown is
   * given back at once, and a call that another one overtakes ends without a result. What does not fit is a `SceneLimitException`, what cannot be read a `ModelException`, and the file is
   * made anew by the next [[LeveledModel.open]]; after both that which is shown stays.
   *
   * @param grain metres of the model at its own scale that a pixel covers: 0 for all of it
   * @return whether there is something to show: false after [[close]] and for a call that was overtaken */
  override def prepare(grain: Double): Boolean = {
    val levels = packed.levelsFor(grain)
    val call = synchronized {
      callCount += 1
      giveBack(ready)
      ready = null
      callCount
    }
    def isLast: Boolean = !isClosed && call == callCount

    reading.synchronized {
      // nothing is ready, so what is shown stays the same until this is
      val base = synchronized(if (isLast) (shown = shown, model = ofScene) else null)
      if (base == null) false
      else {
        val made = make(grain, levels, base.shown, base.model)
        synchronized {
          if (isLast) ready = made else giveBack(made)
          isLast
        }
      }
    }
  }

  /** What is [[prepare]]d is drawn from the next frame on, all of it at once, wherever the model stands by now, hidden or not. Without it nothing is done.
   *
   * @return whether there was something */
  override def show(): Boolean = synchronized {
    val next = ready
    if (next == null) false
    else {
      ready = null
      next.made match {
        case first: SceneModel => ofScene = first
        case levels: SceneLevels => scene.change(levels)
        case _ => ()
      }
      shown = next
      true
    }
  }

  /** A call of [[prepare]] that is on its way ends without a result. */
  override def close(): Unit = synchronized {
    if (!isClosed) {
      isClosed = true
      giveBack(ready)
      ready = null
      val model = ofScene
      if (model != null) model.close()
    }
  }

  private def make(grain: Double, levels: PackedLevels, before: Prepared | Null, model: SceneModel | Null): Prepared = Using.resource(Arena.ofShared()) { memory =>
    given Arena = memory
    if (before == null || model == null) {
      val read = reads(packed.readLevels(levels, cache.images, executor))
      Prepared(grain, levels, read.meshes, scene.load(read.model))
    }
    else if (levels == before.levels) Prepared(grain, levels, before.meshes, made = Unchanged)
    else {
      val read = reads(packed.readChanged(before.levels, levels, cache.images, executor))
      Prepared(grain, levels, before.meshes, scene.loadLevels(model, read.meshes.map(mesh => (of = before.meshes(mesh.number), now = mesh.mesh)), read.images))
    }
  }

  private def reads[T](body: => T): T = try body catch {
    case e: (IOException | RuntimeException) =>
      cache.discard(packed)
      throw new ModelException(packed.file.toString, place = "", s"the prepared model is spoilt or was changed, open it again: $e", e)
  }

  private def giveBack(prepared: Prepared | Null): Unit = if (prepared != null) prepared.made match {
    case first: SceneModel => first.discard()
    case levels: SceneLevels => levels.close()
    case _ => ()
  }

  override def sizeAt(grain: Double): StreamedSize = {
    val levels = packed.levelsFor(grain)
    StreamedSize(geometryOf(levels, _ => true, isFirst = true), imagesOf(levels, _ => true), ofDrawn.materials, ofDrawn.objects)
  }

  /** @param isFirst  its records of versions come too
   *  @param isToCount an image of this content and with so many levels */
  private def sizeOf(levels: PackedLevels, hasMesh: Int => Boolean, hasImage: Int => Boolean, isFirst: Boolean = false)(isToCount: (String, Int) => Boolean): SceneSize =
    SceneSize(geometryOf(levels, hasMesh, isFirst), imagesOf(levels, hasImage).filter(image => isToCount(image.content, image.levelCount)).map(_.bytes).sum)

  private def geometryOf(levels: PackedLevels, hasMesh: Int => Boolean, isFirst: Boolean): GeometrySize = {
    var geometry = GeometrySize.zero
    for ((mesh, i) <- packed.head.meshes.zipWithIndex if mesh.scale > 0 && hasMesh(i)) {
      val lod = levels.lods(i)
      val size = GeometrySize.of(mesh.vertexCounts(lod), mesh.indexCountFrom(lod), mesh.lods.size, mesh.hasColors, mesh.hasWideIndices)
      geometry += (if (isFirst) size else size.copy(versions = 0))
      if (scene.geometry.hasMeshlets) geometry += GeometrySize.ofMeshlets(packed.meshletCountFrom(i, lod))
    }
    geometry
  }

  private def imagesOf(levels: PackedLevels, hasImage: Int => Boolean): ArraySeq[StreamedImage] = {
    val images = for ((image, i) <- packed.head.images.zipWithIndex if hasImage(i)) yield image.from(levels.levels(i))
    images.map(image => StreamedImage(image.content, image.levelCount, image.bytes)).distinct
  }
}


object LeveledModel {
  /** Reads the head of the prepared model, on any thread; the first time it is prepared, some seconds. Nothing is on the card before [[LeveledModel.prepare]].
   *
   * @param source   of a file: [[ModelReaders.source]]
   * @param executor helps with the reading
   * @param maxImageBytes as of [[ImportSettings]] */
  def open(source: ModelSource, cache: ModelCache, scene: Scene, executor: Executor = ForkJoinPool.commonPool, maxImageBytes: Long = ImportSettings.defaultImageBytes)
          (using VulkanDevice): LeveledModel =
    new LeveledModel(cache.open(source, executor, SceneImport.settings(scene, maxImageBytes)), cache, scene, executor)
}
