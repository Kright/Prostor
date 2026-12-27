package me.kright.prostor.importer

import me.kright.prostor.importer.files.KtxTexture
import me.kright.prostor.model.*
import me.kright.prostor.natives.LwjglNatives
import org.lwjgl.stb.STBDXT
import org.lwjgl.util.meshoptimizer.MeshOptimizer

import java.lang.foreign.Arena
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import scala.collection.immutable.{ArraySeq, VectorMap}
import scala.collection.mutable
import scala.util.Using

/** A model as a reader gives it into one that is ready for a scene: tangents, LODs, mips, compressed images. */
object ModelImport {
  /**
   * Works on the thread of the caller and on those that the executor has free, and returns when all is done. What cannot be prepared is a
   * `ModelException`, thrown when no thread works any more, so the caller may close `memory` at once.
   *
   * @param cache  prepared images of runs before
   * @param tell   how many images and meshes are ready, and of how many: on any of those threads, not always in order
   * @param memory of `Arena.ofShared` or `ofAuto`; all streams and texels of the result lie there
   */
  def prepare(model: Model, executor: Executor, settings: ImportSettings = ImportSettings(), cache: ImageCache | Null = null, tell: (Int, Int) => Unit = (_, _) => ())
             (using memory: Arena): Model = {
    StreamMemory.requireShareable(memory.allocate(1), "the result of the import")
    loadNatives()

    val nodes = ArraySeq.from(withDescendants(model.root))
    val materials = nodes.flatMap(_.parts).map(_.material).distinct.map(material => material -> MaterialMaps(material)).to(VectorMap)
    val refusals = ImportRefusals(file = model.root.name)

    Using.resource(ScratchArenas()) { scratch =>
      val jobs = ImportJobs(executor)
      val uses = placedUses(materials.values)
      val (ready, total) = (AtomicInteger(), uses.size + nodes.flatMap(_.parts).map(_.mesh).distinct.size)
      val oneReady = () => tell(ready.incrementAndGet(), total)
      val images = ImageJobs(uses, jobs, scratch, cache, settings.compress, refusals, memory, oneReady)
      val meshes = MeshJobs(nodes, wantTangents = part => materials(part.material).wantTangents, jobs, refusals, memory, if (settings.meshlets) MeshletLimits.standard else null, oneReady)
      images.requireWithin(settings.maxImageBytes)
      tell(0, total)
      images.push()
      meshes.push()
      jobs.run()

      val filled = materials.map((material, maps) => material -> maps.filled(images(_)))
      new Model(
        model.root.mapParts(part => MeshPart(meshes(part.mesh), filled(part.material), part.use, part.limits)),
        model.notes ++ materials.values.flatMap(_.notes) ++ meshes.notes ++ images.notes)
    }
  }

  private def withDescendants(node: Node): Iterator[Node] =
    Iterator(node) ++ node.children.iterator.flatMap(withDescendants)

  /** in the order of the materials, each with the first of them that has it */
  private def placedUses(maps: Iterable[MaterialMaps]): Map[ImageUse, String] = {
    val places = mutable.LinkedHashMap.empty[ImageUse, String]
    for (material <- maps; use <- material.uses) places.getOrElseUpdate(use, s"material '${material.material.name}'")
    places.to(VectorMap)
  }

  /** all of them, for whether a model or the cache needs one is chance: what a program has forgotten to bring is told at its first load */
  private[importer] def loadNatives(): Unit = {
    LwjglNatives.load("lwjgl-meshoptimizer", classOf[MeshOptimizer])
    KtxTexture.loadNatives()
    LwjglNatives.load("lwjgl-stb", classOf[STBDXT])
  }
}
