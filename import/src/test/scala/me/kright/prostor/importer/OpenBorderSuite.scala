package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dTriangle
import me.kright.prostor.importer.leaves.ShownTriangles
import me.kright.prostor.model.Mesh
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena

class OpenBorderSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private def shown(mesh: Mesh, lod: Int = 0): ShownTriangles = ShownTriangles(mesh, WideIndices.of(mesh, lod))

  private def border(mesh: Mesh, lod: Int = 0): Array[Pga3dTriangle] = {
    val edges = OpenBorder.of(shown(mesh, lod))
    if (edges == null) Array.empty else edges.triangles.toArray
  }

  private def sizeOf(mesh: Mesh): Int = border(mesh).length

  private def bothSides(mesh: Mesh): Mesh = {
    val corners = Array.tabulate(mesh.indices.size)(mesh.indices(_))
    Mesh("both sides", FlatArray.from(Iterator.tabulate(mesh.positions.size)(mesh.positions(_))), corners ++ corners.reverse)
  }

  test("a surface ends at the edges of one triangle, by places, be its vertices shared or not, and at those of a sheet with both sides") {
    assert(sizeOf(MeshShapes.ring(inner = 0, outer = 1, corners = 40)) == 40)
    assert(sizeOf(MeshShapes.ring(inner = 0.5, outer = 1, corners = 40)) == 80)
    assert(sizeOf(MeshShapes.sphere(rings = 20)) == 0)
    assert(sizeOf(MeshShapes.flatShaded(MeshShapes.sphere(rings = 20))) == 0)
    assert(sizeOf(MeshShapes.flatShaded(MeshShapes.ring(inner = 0, outer = 1, corners = 40))) == 40)
    assert(sizeOf(bothSides(MeshShapes.ring(inner = 0, outer = 1, corners = 40))) == 40)
  }

  test("the error of a flat piece is no less than the way of its border, by itself and as a small part of a large mesh") {
    val disc = MeshShapes.ring(inner = 0, outer = 0.04, corners = 64)
    val ring = MeshShapes.ring(inner = 0.04, outer = 0.05, corners = 64)
    val dial = MeshShapes.joined(disc, MeshShapes.ring(inner = 0.04, outer = 0.05, corners = 50))
    val ground = MeshShapes.terrain(cells = 100, minX = 1, minZ = 1, side = 0.5, MeshShapes.noisy)
    for ((name, mesh) <- Vector("a disc" -> disc, "of both sides" -> bothSides(disc), "a ring" -> ring, "in its ring" -> dial, "beside a ground" -> MeshShapes.joined(disc, ground))) {
      val made = LodBuilder.build(mesh)
      assert(made.lods.size > 1, name)
      for (lod <- 1 until made.lods.size) {
        val now = border(made, lod)
        val moved = border(made)
          .filter(_.a.toVectorUnsafe.norm < 0.06)
          .map(edge => now.map(_.getNearestPoint(edge.a)).map(place => (place - edge.a).norm).min).max
        assert(made.lods(lod).error >= 0.9 * Math.min(moved, 0.04), s"$name, version $lod of ${made.lods}")
      }
    }
  }
}
