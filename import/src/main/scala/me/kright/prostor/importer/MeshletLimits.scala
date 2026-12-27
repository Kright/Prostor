package me.kright.prostor.importer

/** Of a piece of a mesh, see [[MeshletCutter]]: the numbers to be tuned.
 *
 * @param vertices       the most
 * @param triangles      the most
 * @param splitTriangles from so many on a piece may end early, before a triangle that lies apart or looks another way
 * @param split          how readily it does, 0 for never
 * @param coneWeight     what pieces are made for, 0 to 1: small balls, or normals that go one way */
final case class MeshletLimits(vertices: Int, triangles: Int, splitTriangles: Int, split: Double, coneWeight: Double) derives CanEqual {
  require(vertices >= 3 && vertices <= MeshoptCalls.mostVertices && triangles <= MeshoptCalls.mostTriangles && splitTriangles >= 1 && splitTriangles <= triangles,
    s"$this: ${MeshoptCalls.mostVertices} vertices and ${MeshoptCalls.mostTriangles} triangles are the most")
  require(split >= 0 && split.isFinite && coneWeight >= 0 && coneWeight <= 1, s"$this: weights that are no weights")

  override def toString: String = s"meshlets of $vertices vertices and $splitTriangles to $triangles triangles, split $split, cones $coneWeight"
}

object MeshletLimits {
  /** Of prepared models. With others the cache has other files; what was measured is in `DESIGN.md`. */
  val standard: MeshletLimits = MeshletLimits(vertices = 64, triangles = 124, splitTriangles = 31, split = 2, coneWeight = 0.5)

  given CanEqual[MeshletLimits | Null, Null] = CanEqual.derived
}
