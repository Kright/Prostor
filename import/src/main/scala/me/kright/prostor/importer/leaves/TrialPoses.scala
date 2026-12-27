package me.kright.prostor.importer.leaves

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/**
 * What a mesh with bones may look like, for its versions: a tube that is straight at rest is as good without the rings between its ends, and one that is bent is not. Nobody
 * knows the poses of a program, so these are two that show whatever parts from what: the whole curled along its longest side, once to each of the others,
 * and each bone turned a little in its own way.
 */
final class TrialPoses(mesh: Mesh)(using arena: Arena) {
  private val bones: BoneStream = mesh.bones.nn
  private val centers: Array[Pga3dPoint] = findCenters()

  /** the same mesh in each of the poses; its normals are those at rest */
  val meshes: ArraySeq[Mesh] = {
    val size = mesh.box.size
    val sides = ArraySeq(Pga3dVector(1, 0, 0) -> size.x, Pga3dVector(0, 1, 0) -> size.y, Pga3dVector(0, 0, 1) -> size.z).sortBy(-_._2)
    val (along, length) = sides(0)
    val random = new Random(1)
    if (length == 0) ArraySeq.empty else ArraySeq(sides(1)._1, sides(2)._1).map { towards =>
      posed(centers.map { center =>
        def share: Double = random.between(-TrialPoses.ownTurn, TrialPoses.ownTurn)
        val own = Pga3dRotor.rotation(towards, towards + Pga3dVector(share, share, share))
        curled(center, along, towards, length) * about(center, own)
      })
    }
  }

  /** as of a stick bent into an arc, whose middle stays */
  private def curled(point: Pga3dPoint, along: Pga3dVector, towards: Pga3dVector, length: Double): Placement = {
    val fromMiddle = point - mesh.box.center
    val way = fromMiddle.antiDotI(along)
    val radius = length / TrialPoses.curl
    val angle = way / radius
    val (cos, sin) = (Math.cos(angle), Math.sin(angle))
    val move = along * (radius * sin - way) + towards * (radius * (1 - cos))
    val onAxis = mesh.box.center + along * way
    Placement(Pga3dTranslator.addVector(move).toMotor) * about(onAxis, Pga3dRotor.rotation(along, along * cos + towards * sin))
  }

  private def about(center: Pga3dPoint, turn: Pga3dRotor): Placement = {
    val origin = center.toVectorUnsafe
    Placement(Pga3dTranslator.addVector(origin - turn.sandwich(origin)).geometric(turn))
  }

  private def posed(places: Array[Placement]): Mesh = {
    val positions = PositionStream.allocate(mesh.positions.size)
    for (i <- FastRange(positions.size)) {
      val point = mesh.positions(i)
      var sum = Pga3dVector.zero
      eachShare(i)((bone, share) => sum = sum + places(bone)(point).toVectorUnsafe * share)
      positions(i) = sum.toPointUnsafe
    }
    new Mesh(mesh.name, positions, mesh.surface, mesh.hasTangents, mesh.colors, mesh.indices, mesh.lods)
  }

  /** of what each bone moves; the zero for one that moves nothing */
  private def findCenters(): Array[Pga3dPoint] = {
    var count = 0
    for (i <- FastRange(bones.size)) eachShare(i)((bone, _) => count = Math.max(count, bone + 1))
    val sums = Array.fill(count)(Pga3dVector.zero)
    val shares = new Array[Double](count)
    for (i <- FastRange(bones.size)) {
      eachShare(i) { (bone, share) =>
        sums(bone) = sums(bone) + mesh.positions(i).toVectorUnsafe * share
        shares(bone) += share
      }
    }
    Array.tabulate(count)(bone => if (shares(bone) > 0) (sums(bone) / shares(bone)).toPointUnsafe else Pga3dPoint(0, 0, 0))
  }

  private inline def eachShare(vertex: Int)(inline body: (Int, Double) => Unit): Unit = {
    for (k <- 0 until 4) {
      val share = bones.share(vertex, k)
      if (share > 0) body(bones.bone(vertex, k), share)
    }
  }
}

object TrialPoses {
  /** radians between the directions of both ends */
  private val curl = 1.5

  /** the tangent of the most that a bone turns by itself about one axis */
  private val ownTurn = 0.2
}
