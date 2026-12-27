package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.importer.leaves.ShownTriangles

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** How far the versions of a mesh have moved the border of its surface, each loose piece by itself: a disc that has shrunk away from its rim lies at the rim still.
 *
 * What is wrong inside is told by [[LodMeasure]].
 *
 * @param border of `first`, by [[OpenBorder]] */
final class BorderMeasure(first: ShownTriangles, border: ShownTriangles)(using Arena) {
  private val pieces = LoosePieces(first.mesh, first.indices)
  private val surface = SurfaceDistance(first, metresPerUv = 0)

  private val pieceOfVertex: Array[Int] = {
    val result = new Array[Int](first.mesh.positions.size)
    for (corner <- FastRange(first.indices.size)) result(first.indices(corner)) = pieces.ofTriangle(corner / 3)
    result
  }

  /** Metres that the border lies off the version, or that of the version off the surface, but no more than half the size of that line: a tube that has lost its end is as
   * wrong as it is wide.
   *
   * @param version to a version of the same mesh
   * @param known   an error that it has: it is returned if this is no larger, and sooner */
  def farthest(version: SurfaceDistance, known: Double): Double = {
    val ofFirst = farthest(border, version, known, BorderMeasure.corner)
    val now = OpenBorder.of(version.version)
    if (now != null) farthest(now, surface, ofFirst, BorderMeasure.between) else ofFirst
  }

  private def farthest(edges: ShownTriangles, from: SurfaceDistance, known: Double, shares: ArraySeq[Double]): Double = {
    val halfSizes = BorderMeasure.halfSizesOfLines(edges)
    var result = known
    for (edge <- 0 until edges.triangles.size by Math.max(1, edges.triangles.size / BorderMeasure.enoughEdges)) {
      if (halfSizes(edge) > result) {
        val piece = pieceOfVertex(edges.indices(3 * edge))
        for (share <- shares) {
          val place = edges.triangles(edge).getInterpolatedPoint(share, 0)
          result = Math.max(result, from.within(halfSizes(edge), place, enough = result)(triangle => pieceOfVertex(from.version.indices(3 * triangle)) == piece))
        }
      }
    }
    result
  }
}

object BorderMeasure {
  given CanEqual[BorderMeasure | Null, Null] = CanEqual.derived

  private inline val enoughEdges = 25_000

  // the edges of the first version are short; the corners of a later one are among its own
  private val corner = ArraySeq(0.0)
  private val between = ArraySeq(0.5, 0.25, 0.75)

  /** null for a closed surface */
  def of(first: ShownTriangles)(using Arena): BorderMeasure | Null = {
    val border = OpenBorder.of(first)
    if (border != null) BorderMeasure(first, border) else null
  }

  /** for each edge, of the line that it is a part of */
  private def halfSizesOfLines(edges: ShownTriangles): Array[Double] = {
    val lines = LoosePieces(edges.mesh, edges.indices)
    val boxes = new Array[Pga3dAABB | Null](lines.count)
    edges.triangles.foreachWithIndex { (edge, i) =>
      val known = boxes(lines.ofTriangle(i))
      boxes(lines.ofTriangle(i)) = if (known == null) edge.toAABB else known.union(edge.toAABB)
    }
    lines.ofTriangle.map(boxes(_).nn.halfSize.norm)
  }
}
