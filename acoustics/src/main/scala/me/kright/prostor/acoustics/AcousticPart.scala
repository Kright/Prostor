package me.kright.prostor.acoustics

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dEdge, Pga3dTriangle}
import me.kright.prostor.model.{Mesh, Placement}

/** Triangles of one material, on the heap.
 *
 * @param triangles with their fronts counter-clockwise: only the front of what is flat is a ground
 * @param edges     to draw it */
final class AcousticPart(val triangles: FlatArray[Pga3dTriangle], val edges: FlatArray[Pga3dEdge], val material: AcousticMaterial)


object AcousticPart {
  /** @param lod which of its versions */
  def apply(mesh: Mesh, material: AcousticMaterial, place: Placement = Placement.id, lod: Int = 0): AcousticPart = new AcousticPart(
    FlatArray.from(mesh.triangles(lod).iterator.map(one => Pga3dTriangle(place(one.a), place(one.b), place(one.c)))),
    FlatArray.from(mesh.edges(lod).iterator.map(one => Pga3dEdge(place(one.a), place(one.b)))),
    material)
}
