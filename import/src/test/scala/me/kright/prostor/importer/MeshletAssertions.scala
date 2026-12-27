package me.kright.prostor.importer

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Mesh, MeshletStream}
import org.scalatest.Assertions

import scala.util.Random

object MeshletAssertions extends Assertions {
  /** each piece of each version */
  def eachPiece(mesh: Mesh)(action: (MeshletStream, Int) => Unit): Unit = {
    val pieces = mesh.meshlets.nn.pieces
    for (i <- 0 until pieces.size) action(pieces, i)
  }

  def verticesOf(mesh: Mesh, pieces: MeshletStream, i: Int): Seq[Int] =
    (pieces.firstIndex(i) until pieces.firstIndex(i) + pieces.indexCount(i)).map(mesh.indices(_))

  /** as they are kept, in floats */
  def assertBallsHold(mesh: Mesh): Unit = eachPiece(mesh) { (pieces, i) =>
    val farthest = verticesOf(mesh, pieces, i).map(vertex => (mesh.positions(vertex) - pieces.center(i)).norm).max
    assert(farthest <= pieces.radius(i) && pieces.radius(i) <= farthest * 1.000001, s"$mesh, piece $i")
  }

  /** From eyes near and far that the test by the cone just lets pass no triangle of the piece is seen.
   *
   * @return how many eyes there were, and from how many a triangle is seen if the cutoff is less by 4 of its steps */
  def assertTurnedAwayAreUnseen(mesh: Mesh, random: Random): (turned: Int, seenThroughNarrower: Int) = {
    var (turned, seenThroughNarrower) = (0, 0)
    eachPiece(mesh) { (pieces, i) =>
      val axis = pieces.axis(i)
      if (axis.norm > 0 && pieces.radius(i) > 0) for (distance <- Vector(1.01, 1.5, 4.0, 1000.0); _ <- 0 until 3) {
        val along = axis.normalizedByNorm
        val aside = Pga3dVector.crossRightHanded(axis, Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian())).normalizedByNorm
        def eye(angle: Double): Pga3dPoint = pieces.center(i) - (along * Math.cos(angle) + aside * Math.sin(angle)) * (distance * pieces.radius(i))

        def lastPassed(cutoff: Double): Option[Pga3dPoint] =
          if (!MeshletFigures.isTurnedAway(pieces, i, eye(0), cutoff)) None
          else {
            var (in, out) = (0.0, Math.PI)
            for (_ <- 0 until 50) {
              val middle = (in + out) / 2
              if (MeshletFigures.isTurnedAway(pieces, i, eye(middle), cutoff)) in = middle else out = middle
            }
            Some(eye(in))
          }

        for (eye <- lastPassed(pieces.cutoff(i))) {
          turned += 1
          assert(!isAnySeen(mesh, pieces, i, eye), s"$mesh, piece $i, from $eye at $distance of its radius")
        }
        if (lastPassed(pieces.cutoff(i) - 4 / 127.0).exists(isAnySeen(mesh, pieces, i, _))) seenThroughNarrower += 1
      }
    }
    (turned = turned, seenThroughNarrower = seenThroughNarrower)
  }

  private def isAnySeen(mesh: Mesh, pieces: MeshletStream, i: Int, eye: Pga3dPoint): Boolean =
    verticesOf(mesh, pieces, i).grouped(3).exists { corners =>
      val a = mesh.positions(corners(0))
      Pga3dVector.crossRightHanded(mesh.positions(corners(1)) - a, mesh.positions(corners(2)) - a).antiDotI(eye - a) > 0
    }
}
