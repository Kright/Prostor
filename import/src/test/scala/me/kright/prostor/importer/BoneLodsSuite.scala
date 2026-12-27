package me.kright.prostor.importer

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.leaves.ShownTriangles
import me.kright.prostor.model.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** versions of meshes with bones, looked at in poses that the import has not tried */
class BoneLodsSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()
  private val length = 2.0
  private val rings = 96
  private val tube = SolidMesh.loft("tube", ArraySeq.tabulate(rings + 1) { i =>
    ArraySeq.tabulate(16)(k => Pga3dPoint(length * i / rings, 0.1 * Math.cos(k * Math.PI / 8), 0.1 * Math.sin(k * Math.PI / 8)))
  })

  private def held(mesh: Mesh, bones: Int): Mesh = {
    val shares = BoneStream.allocate(mesh.positions.size)
    for (i <- 0 until mesh.positions.size) {
      val place = Math.clamp(mesh.positions.x(i) / length * bones - 0.5, 0.0, bones - 1.0)
      val bone = Math.min(place.toInt, bones - 2)
      shares.set(i, bone, 1 - (place - bone), bone + 1, place - bone)
    }
    new Mesh(mesh.name, mesh.positions, mesh.surface, mesh.hasTangents, mesh.colors, mesh.indices, mesh.lods, bones = shares)
  }

  private def bent(mesh: Mesh, places: Int => Placement): Mesh = {
    val stream = mesh.bones.nn
    val positions = PositionStream.allocate(mesh.positions.size)
    for (i <- 0 until positions.size) {
      positions(i) = (0 until 4).filter(stream.share(i, _) > 0).map(k => places(stream.bone(i, k))(mesh.positions(i)).toVectorUnsafe * stream.share(i, k))
        .foldLeft(Pga3dVector.zero)(_ + _).toPointUnsafe
    }
    new Mesh(mesh.name, positions, mesh.surface, mesh.hasTangents, mesh.colors, mesh.indices, mesh.lods)
  }

  /** metres that the surface of each version is from that of the first one, in this pose */
  private def losses(mesh: Mesh, places: Int => Placement): Seq[Double] = {
    val moved = bent(mesh, places)
    val measure = LodMeasure(ShownTriangles(moved, WideIndices.of(moved, 0)))
    moved.lods.indices.map(lod => measure.error(ShownTriangles(moved, WideIndices.of(moved, lod))))
  }

  /** an arc from zero on, as of a bow */
  private def arc(bones: Int, angle: Double): Int => Placement = { bone =>
    val middle = length * (bone + 0.5) / bones
    val radius = length / angle
    val turned = middle / radius
    Placement.at(radius * Math.sin(turned), radius * (1 - Math.cos(turned)), 0, bank = turned) * Placement.at(-middle, 0, 0)
  }

  test("a tube that is straight at rest keeps the rings it bends at, and the error of each version is near to what is lost") {
    for (bones <- Seq(4, 24)) {
      val versions = LodBuilder.build(held(tube, bones))
      assert(versions.lods.size >= 3)
      for (angle <- Seq(0.5, -1.0, 2.0)) {
        val lost = losses(versions, arc(bones, angle))
        info(s"$bones bones, $angle rad: " + versions.lods.zip(lost).map((lod, loss) => f"${lod.indexCount / 3} triangles, error ${lod.error}%.4f, lost $loss%.4f").mkString("; "))
        for ((lod, loss) <- versions.lods.zip(lost)) assert(loss < 2 * lod.error + 1e-4)
      }
      assert(versions.lods.filter(_.indexCount <= versions.lods(0).indexCount / 4).map(_.error).min < 0.01, "rings go before what is between bones")
    }
  }

  test("without a look at the bones it would be a stick: the test can tell") {
    val blind = LodBuilder.build(tube)
    val versions = new Mesh("blind", blind.positions, blind.surface, blind.hasTangents, blind.colors, blind.indices, blind.lods, bones = held(blind, 24).bones)
    val lost = losses(versions, arc(24, 2.0))
    assert(versions.lods.zip(lost).exists((lod, loss) => loss > 10 * lod.error + 0.01), lost)
  }

  test("parts that lie at one another on bones of their own part in every version") {
    def ball(x: Double, bone: Int): Mesh = SolidMesh.sphere("ball", radius = 0.5, rings = 24).transformed(Placement.at(x, 0, 0).toMatrix).onBone(bone)
    val versions = LodBuilder.build(Mesh.joined("pair", ball(-0.5, 0), ball(0.5, 1)))
    assert(versions.lods.size >= 4)
    val lost = losses(versions, bone => Placement.at(if (bone == 0) -2 else 2, 0, 0))
    info(versions.lods.zip(lost).map((lod, loss) => f"${lod.indexCount / 3} triangles, error ${lod.error}%.4f, lost $loss%.4f").mkString("; "))
    for ((lod, loss) <- versions.lods.zip(lost)) assert(loss < 2 * lod.error + 1e-4)
  }

  test("no triangle of a version reaches from a part into the one that goes on where it ends, on another bone, be it all of creases") {
    def half(minX: Double, bone: Int): Mesh =
      MeshShapes.flatShaded(MeshShapes.terrain(cells = 40, minX, minZ = 0, side = 2, height = (x, z) => 0.1 * Math.sin(5 * x + z))).onBone(bone)
    val cut = VertexMerger.merge(Mesh.joined("cut", half(0, 0), half(2, 1)))
    // without poses, for in some of a program both parts may go one way at the cut
    val simplifier = MeshSimplifier(cut, metresPerUv = 0, fixed = Set.empty)
    var indices = WideIndices.of(cut, lod = 0)
    for (_ <- 0 until 4) {
      val simpler = simplifier.halved(indices)
      assert(simpler.size < 0.7 * indices.size)
      indices = simpler
      for (t <- 0 until indices.size / 3) {
        assert((0 until 3).map(k => cut.bones.nn.bone(indices(3 * t + k), 0)).distinct.size == 1, s"triangle $t of ${indices.size / 3}")
      }
    }
  }
}
