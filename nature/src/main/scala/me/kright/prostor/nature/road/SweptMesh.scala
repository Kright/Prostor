package me.kright.prostor.nature.road

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.{Material, MeshPart, Model, Node, Placement, SolidMesh}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** An outline drawn along a line: in pieces, each with versions of its own, for its near end is fine while the far one is coarse. */
private[nature] object SweptMesh {
  /** metres */
  private inline val ofPiece = 100.0

  /** @param along metres of each of `outlines`
   * @param outlines in the world, of as many points */
  def apply(name: String, material: Material, along: Array[Double], outlines: ArraySeq[ArraySeq[Pga3dPoint]])(using Arena): Model = {
    val origin = outlines(0)(0)
    val nearZero = outlines.map(_.map(point => Pga3dPoint(point.x - origin.x, point.y - origin.y, point.z - origin.z)))
    val count = Math.max(Math.round((along.last - along(0)) / ofPiece).toInt, 1)
    // the outline at which each piece begins, and the last one
    val starts = (0 to count).map(i => along.indexWhere(_ >= along(0) + (along.last - along(0)) * i / count - 1e-6)).distinct
    var passed = 0.0
    val parts = for (i <- ArraySeq.from(starts.indices.tail)) yield {
      val mesh = SolidMesh.loft(s"$name ${i - 1}", nearZero.slice(starts(i - 1), starts(i) + 1))
      // a picture that repeats goes on over the end of a piece
      val metres = (0 until mesh.positions.size).map(mesh.surface.v).max
      for (vertex <- 0 until mesh.positions.size) mesh.surface.setUv(vertex, mesh.surface.u(vertex), mesh.surface.v(vertex) + passed)
      passed += metres
      MeshPart(mesh, material)
    }
    Model(Node(name, Placement.at(origin.x, origin.y, origin.z), parts = parts))
  }
}
