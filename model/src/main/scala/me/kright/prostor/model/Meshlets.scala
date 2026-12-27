package me.kright.prostor.model

import scala.collection.immutable.ArraySeq

/** The triangles of a mesh in pieces, each drawn or left out whole. A piece belongs to one version, and those of a version follow one another as its indices do.
 *
 * @param firsts of each version that is there the number of its first piece, and the count of all at the end */
final class Meshlets(val pieces: MeshletStream, val firsts: ArraySeq[Int]) {
  def first(lod: Int): Int = firsts(lod)

  def count(lod: Int): Int = firsts(lod + 1) - firsts(lod)

  /** The pieces of each version are all of its triangles, once. */
  private[model] def requireOf(mesh: String, lods: ArraySeq[MeshLod]): Unit = {
    StreamMemory.requireShareable(pieces.memory, s"$mesh, meshlets")
    require(firsts.size == lods.size + 1 && firsts.head == 0 && firsts.last == pieces.size,
      s"$mesh has ${lods.size} lods and ${pieces.size} meshlets, which begin at ${firsts.mkString(", ")}")
    for (i <- lods.indices) {
      val lod = lods(i)
      var next = lod.firstIndex
      for (piece <- firsts(i) until firsts(i + 1)) {
        val count = pieces.indexCount(piece)
        require(pieces.firstIndex(piece) == next && count > 0 && count % 3 == 0,
          s"$mesh, lod $i: its meshlet $piece has $count indices from ${pieces.firstIndex(piece)} on, and those before it end at $next")
        val center = pieces.center(piece)
        require(center.x.isFinite && center.y.isFinite && center.z.isFinite && pieces.radius(piece) >= 0 && pieces.radius(piece).isFinite,
          s"$mesh, lod $i: its meshlet $piece has the ball of ${pieces.radius(piece)} around $center")
        next = Math.addExact(next, count)
      }
      require(next == lod.firstIndex + lod.indexCount, s"$mesh, lod $i: its meshlets end at the index $next, not with $lod")
    }
  }
}

object Meshlets {
  given CanEqual[Meshlets | Null, Null] = CanEqual.derived
}
