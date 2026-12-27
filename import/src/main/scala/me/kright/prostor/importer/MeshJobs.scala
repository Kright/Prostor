package me.kright.prostor.importer

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.importer.leaves.{CrowdedPlaces, CutOutMasks, LeafMaterial}
import me.kright.prostor.model.{LodLimits, Mesh, MeshPart, MeshUse, Node}

import java.lang.foreign.Arena
import java.util.concurrent.ConcurrentHashMap
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Prepares each mesh of the nodes once, for all parts that hold it.
 *
 * @param meshlets of those that are drawn, null if none is to be cut */
private final class MeshJobs(nodes: ArraySeq[Node], wantTangents: MeshPart => Boolean, jobs: ImportJobs, refusals: ImportRefusals, memory: Arena,
                             meshlets: MeshletLimits | Null, oneReady: () => Unit) {
  private val drawn = nodes.map(_.parts.filter(_.use == MeshUse.Drawn))
  private val meshes = nodes.flatMap(_.parts).map(_.mesh).distinct
  private val withTangents = drawn.flatten.filter(wantTangents).map(_.mesh).toSet
  private val materials = drawn.flatten.groupMap(_.mesh)(_.material)
  private val limits = drawn.flatten.groupMapReduce(_.mesh)(_.limits)(_.within(_))
  private val masks = CutOutMasks()
  private val prepared = ConcurrentHashMap[Mesh, Mesh]()

  /** once the jobs are done */
  def apply(mesh: Mesh): Mesh = prepared.get(mesh).nn

  def notes: ArraySeq[String] =
    meshes.filter(mesh => apply(mesh).lods.size == mesh.lods.size && CrowdedPlaces.areIn(apply(mesh)))
      .map(mesh => s"$mesh: no new LODs, no new tangents, for too many of its triangles meet in one place")

  /** Seams first: a mesh keeps those of all its nodes. */
  def push(): Unit = {
    val touching = drawn.map(_.map(_.mesh).distinct).distinct.filter(_.size > 1)
    val seams = mutable.HashMap.empty[Mesh, Set[Pga3dPoint]].withDefaultValue(Set.empty)
    val searches = touching.map { group =>
      () => {
        val places = SeamFinder.sharedPlaces(group)
        seams.synchronized(group.foreach(mesh => seams(mesh) ++= places))
      }
    }
    // the largest are pushed last and so begin first: one of them may take as long as all the rest
    jobs.push(searches, last = () => meshes.sortBy(_.lods(0).indexCount).foreach(mesh => push(mesh, seams(mesh))))
  }

  private def push(mesh: Mesh, seams: Set[Pga3dPoint]): Unit =
    jobs.push { () =>
      val pieces = if (materials.contains(mesh)) meshlets else null
      refusals.at(mesh.toString)(prepared.put(mesh, MeshPreparer.prepare(mesh, withTangents(mesh), seams, leavesOf(mesh), limits.getOrElse(mesh, LodLimits.none), pieces)(using memory)))
      oneReady()
    }

  private def leavesOf(mesh: Mesh): LeafMaterial | Null = LeafMaterial.of(materials.getOrElse(mesh, ArraySeq.empty), masks)
}
