package me.kright.prostor.importer

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{IndexStream, Mesh, MeshletStream, PositionStream}
import org.lwjgl.util.meshoptimizer.MeshOptimizer.nmeshopt_analyzeVertexCache

import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.Arena
import scala.util.Using

/** What the pieces of one version are worth.
 *
 * @param indices all of the version, in the order of the pieces, as wide ones */
final class MeshletFigures(positions: PositionStream, indices: IndexStream, pieces: MeshletStream) {
  private val all = 0 until pieces.size
  private val triangles = indices.size / 3

  val count: Int = pieces.size
  val trianglesOfPiece: Double = triangles.toDouble / count
  val verticesOfPiece: Double = all.map(verticesOf(_).size.toDouble).sum / count
  /** the mean by triangles, 1 for pieces that are never turned away */
  val cutoff: Double = all.map(i => pieces.cutoff(i) * pieces.indexCount(i)).sum / indices.size

  /** of the great circles of all balls to the surface: how much larger than the pieces the balls are */
  val ballsToSurface: Double = all.map(i => Math.PI * pieces.radius(i) * pieces.radius(i)).sum / MeshletFigures.areaOf(positions, indices)

  /** the shares of the triangles that are in pieces turned away whole, and that are turned away themselves, from `eyes` */
  def turnedAway(eyes: Seq[Pga3dPoint]): (pieces: Double, triangles: Double) = {
    val ofPieces = eyes.map(eye => all.filter(MeshletFigures.isTurnedAway(pieces, _, eye)).map(pieces.indexCount(_)).sum.toDouble / indices.size)
    val ofTriangles = eyes.map { eye =>
      (0 until triangles).count { t =>
        val (a, b, c) = (positions(indices(3 * t)), positions(indices(3 * t + 1)), positions(indices(3 * t + 2)))
        Pga3dVector.crossRightHanded(b - a, c - a).antiDotI(a - eye) >= 0
      }.toDouble / triangles
    }
    (pieces = ofPieces.sum / eyes.size, triangles = ofTriangles.sum / eyes.size)
  }

  private def verticesOf(piece: Int): Set[Int] =
    (pieces.firstIndex(piece) until pieces.firstIndex(piece) + pieces.indexCount(piece)).map(indices(_)).toSet
}

object MeshletFigures {
  /** the test of `docs/meshlets.md` */
  def isTurnedAway(pieces: MeshletStream, i: Int, eye: Pga3dPoint): Boolean = isTurnedAway(pieces, i, eye, pieces.cutoff(i))

  /** as if its cone had another cutoff */
  def isTurnedAway(pieces: MeshletStream, i: Int, eye: Pga3dPoint, cutoff: Double): Boolean = {
    val way = pieces.center(i) - eye
    way.antiDotI(pieces.axis(i)) >= cutoff * way.norm + pieces.radius(i)
  }

  /** 26 sides of a mesh, three of its radii away */
  def eyesAround(mesh: Mesh): Seq[Pga3dPoint] =
    for (x <- -1 to 1; y <- -1 to 1; z <- -1 to 1 if x != 0 || y != 0 || z != 0) yield
      mesh.sphere.center + Pga3dVector(x, y, z).normalizedByNorm * (3 * mesh.sphere.r)

  /** vertices that a card transforms for each triangle, by the rules that meshoptimizer has for makes of cards; the first is a plain cache of 16 */
  def missesOfCards(indices: IndexStream, vertexCount: Int): Vector[Double] =
    Vector((16, 0, 0), (32, 32, 32), (14, 64, 128), (128, 0, 0)).map((cache, warp, group) => misses(indices, vertexCount, cache, warp, group))

  private def misses(indices: IndexStream, vertexCount: Int, cache: Int, warp: Int, group: Int): Double =
    Using.resource(Arena.ofConfined()) { scratch =>
      val statistics = scratch.allocate(16, 4)
      nmeshopt_analyzeVertexCache(indices.memory.address, indices.size, vertexCount, cache, warp, group, statistics.address)
      statistics.get(JAVA_INT, 0).toDouble / (indices.size / 3)
    }

  private def areaOf(positions: PositionStream, indices: IndexStream): Double =
    (0 until indices.size by 3).map { i =>
      val a = positions(indices(i))
      Pga3dVector.crossRightHanded(positions(indices(i + 1)) - a, positions(indices(i + 2)) - a).norm / 2
    }.sum
}
