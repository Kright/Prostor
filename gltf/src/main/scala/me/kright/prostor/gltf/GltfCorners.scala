package me.kright.prostor.gltf

/** The corners of triangles, three after three, as numbers of vertices in the file; each is below `vertexCount`. */
final class GltfCorners(mode: TriangleMode, indices: GltfAccessor | Null, vertexCount: Int, place: GltfPlace) {
  if (indices != null && !indices.component.isIndex) place.refuse(s"${indices.name}, the indices, is of type ${indices.component}")
  if (indices != null && indices.normalized) place.refuse(s"${indices.name}, the indices, is normalized")

  val size: Int = {
    val run = if (indices != null) indices.count else vertexCount
    val corners = mode.cornerCount(run)
    if (corners == 0 || corners % 3 != 0) place.refuse(s"$run vertices do not make triangles, mode $mode")
    if (corners > Int.MaxValue) place.refuse(s"$corners corners of triangles, more than ${Int.MaxValue}")
    corners.toInt
  }

  def apply(corner: Int): Int = {
    val i = mode.vertex(corner)
    if (indices == null) return i

    val vertex = indices(i, 0)
    if (vertex >= vertexCount) place.refuse(s"index $i is ${vertex.toLong}, there are $vertexCount vertices")
    vertex.toInt
  }
}
