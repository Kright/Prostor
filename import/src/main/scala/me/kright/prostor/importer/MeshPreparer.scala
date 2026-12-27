package me.kright.prostor.importer

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.importer.leaves.{CrowdedPlaces, LeafMaterial}
import me.kright.prostor.model.{LodLimits, Mesh}

import java.lang.foreign.Arena
import scala.util.Using

/** All that is done to one mesh. One that has several versions keeps them, with their errors. One with [[CrowdedPlaces]] is only merged, and not cut. */
object MeshPreparer {
  /**
   * @param withTangents whether a material asks for them; those of the file are kept
   * @param seams        places shared with other parts of the nodes that hold the mesh, of [[SeamFinder]]
   * @param limits       of the versions that are made
   * @param leaves       what its materials let leaves be, null if they are for bodies
   * @param meshlets     of the pieces it is cut into, null if it is not to be; one with bones never is
   * @return in the given arena, with nothing else there
   */
  def prepare(mesh: Mesh, withTangents: Boolean, seams: Set[Pga3dPoint] = Set.empty, leaves: LeafMaterial | Null = null, limits: LodLimits = LodLimits.none,
              meshlets: MeshletLimits | Null = null)(using memory: Arena): Mesh =
    Using.resource(Arena.ofShared()) { scratch =>
      val merged = VertexMerger.merge(mesh)(using scratch)
      if (CrowdedPlaces.areIn(merged)) {
        VertexMerger.merge(mesh)(using memory)
      } else {
        val lit = if (withTangents && !mesh.hasTangents) TangentBuilder.build(merged)(using scratch) else merged
        val versioned = if (lit.lods.size > 1 || limits.most == 1) lit else LodBuilder.build(lit, seams, leaves, limits)(using scratch)
        VertexOrder.order(versioned, if (mesh.bones == null) meshlets else null)(using memory)
      }
    }
}
