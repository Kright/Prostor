package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

class MeshletCutterSuite extends AnyFunSuite {
  import MeshletAssertions.*

  private given Arena = Arena.ofAuto()

  /** triangles of all shapes, needles among them, some of which share vertices, about a point `far` away */
  private def soup(seed: Int, size: Double, far: Double): Mesh = {
    val random = Random(seed)
    def step(length: Double): Pga3dVector = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()) * length

    val points = Array.fill(3000)(Pga3dPoint(far, -far, far / 3) + step(size))
    // some lie nearly on a line with the two before them
    for (i <- 2 until points.length by 5) {
      points(i) = points(i - 2) + (points(i - 1) - points(i - 2)) * random.nextDouble() + step(size * Math.pow(10, -random.between(1.0, 7.0)))
    }
    val triangles = Array.tabulate(4000)(t => if (t % 4 == 0) Array(3 * t, 3 * t + 1, 3 * t + 2).map(_ % points.length) else Array.fill(3)(random.nextInt(points.length))).flatten
    Mesh(s"soup $seed", FlatArray.from(points), triangles)
  }

  private lazy val shapes: Vector[Mesh] = Vector(
    MeshShapes.terrain(cells = 60, minX = 0, minZ = 0, side = 3, MeshShapes.noisy),
    MeshShapes.sphere(rings = 40),
    // where a float has steps of a third of a cell: no two triangles are alike, some are needles
    MeshShapes.terrain(cells = 60, minX = 1000, minZ = 1000, side = 0.01, (x, _) => 0.3 * x),
    MeshShapes.flatShaded(MeshShapes.sphere(rings = 30)),
    MeshShapes.beveledPost(width = 0.4, length = 6, bevel = 0.01, cells = 90),
    MeshShapes.leaves(1500),
    MeshShapes.crown(1500, side = 0.4),
    MeshShapes.fan(3000)) ++ Vector.tabulate(4)(seed => soup(seed, size = Math.pow(10, seed - 2), far = if (seed == 3) 1e6 else 10.0 * seed))

  private lazy val prepared: Vector[(cut: Mesh, whole: Mesh)] = shapes.map { mesh =>
    (cut = MeshPreparer.prepare(mesh, withTangents = false, meshlets = MeshletLimits.standard), whole = MeshPreparer.prepare(mesh, withTangents = false))
  }

  test("a mesh that is cut has the versions, errors and triangles of one that is not, each once and with its front") {
    for ((cut, whole) <- prepared) {
      assert(whole.meshlets == null && cut.meshlets.nn.firsts.size == cut.lods.size + 1)
      assert(cut.lods == whole.lods && cut.positions.size == whole.positions.size && cut.indices.wide == whole.indices.wide)
      for (lod <- whole.lods.indices) assert(MeshAssertions.cornersOf(cut, lod) == MeshAssertions.cornersOf(whole, lod), s"$whole, version $lod")
    }
    assert(prepared.count(_.whole.lods.size > 3) > 4)
  }

  test("no piece has more vertices or triangles than the limits allow, and they are filled") {
    for (limits <- Vector(MeshletLimits.standard, MeshletLimits(3, 1, 1, 0, 0), MeshletLimits(20, 7, 2, 1, 1), MeshletLimits(256, 512, 512, 0, 0.5)); mesh <- shapes.take(3)) {
      val cut = VertexOrder.order(VertexMerger.merge(mesh), limits)
      eachPiece(cut) { (pieces, i) =>
        assert(verticesOf(cut, pieces, i).distinct.size <= limits.vertices && pieces.indexCount(i) <= 3 * limits.triangles, s"$mesh, $limits")
      }
      val least = Math.max(cut.positions.size.toDouble / limits.vertices, cut.lods(0).indexCount / 3.0 / limits.triangles)
      assert(cut.meshlets.nn.pieces.size < 2.5 * least, s"$mesh, $limits")
    }
    for ((vertices, triangles, least, split, weight) <- Vector((2, 1, 1, 0.0, 0.0), (257, 1, 1, 0.0, 0.0), (3, 1, 0, 0.0, 0.0), (3, 1, 2, 0.0, 0.0), (3, 513, 1, 0.0, 0.0),
      (3, 1, 1, -1.0, 0.0), (3, 1, 1, 0.0, -0.1), (3, 1, 1, 0.0, Double.NaN))) {
      assertThrows[IllegalArgumentException](MeshletLimits(vertices, triangles, least, split, weight))
    }
  }

  test("the ball of a piece, as it is kept, holds each of its vertices, and is no larger than its centre asks for") {
    for ((mesh, _) <- prepared) assertBallsHold(mesh)
  }

  test("a piece that is turned away whole by its cone in steps of 1/127 shows no triangle, from eyes that the test just lets pass too") {
    val random = Random(5)
    val checked = prepared.map((mesh, _) => assertTurnedAwayAreUnseen(mesh, random))
    val (turned, seen) = (checked.map(_.turned).sum, checked.map(_.seenThroughNarrower).sum)
    info(s"$turned eyes from which a piece is turned away, $seen that see a triangle where the cutoff is less by 4 steps")
    assert(turned > 3000 && seen > 500)
  }

  test("the least height of the triangles of a piece is told, nearly to the last digit of a float and no more than it is") {
    for ((mesh, _) <- prepared) eachPiece(mesh) { (pieces, i) =>
      val heights = verticesOf(mesh, pieces, i).map(mesh.positions(_)).grouped(3).filter(_.distinct.size == 3).map { corners =>
        val sides = Vector(corners(1) - corners(0), corners(2) - corners(1), corners(0) - corners(2))
        Pga3dVector.crossRightHanded(sides(0), sides(1)).norm / sides.map(_.norm).max
      }
      val least = heights.min
      assert(pieces.narrowest(i) <= least && pieces.narrowest(i) >= least * (1 - 1e-5), s"$mesh, piece $i")
    }
    // else all pieces of a mesh would lose the test by the cone
    assert(prepared.forall((mesh, _) => (0 until mesh.meshlets.nn.pieces.size).exists(mesh.meshlets.nn.pieces.narrowest(_) > 0)))
  }

  test("triangles without area, all in one place or too large for squares of floats, are in pieces that are never turned away") {
    val line = Mesh("line", FlatArray.from(Array.tabulate(300)(i => Pga3dPoint(i, 0, 0))), Array.range(0, 300))
    val huge = MeshShapes.sphere(rings = 10)
    for (i <- 0 until huge.positions.size) huge.positions(i) = Pga3dPoint(huge.positions.x(i) * 1e30, huge.positions.y(i) * 1e30, huge.positions.z(i) * 1e30)
    for (mesh <- Vector(line, Mesh("place", FlatArray.from(Array.fill(3)(Pga3dPoint(1, 2, 3))), Array(0, 1, 2)), huge)) {
      val cut = VertexOrder.order(mesh, MeshletLimits.standard)
      eachPiece(cut) { (pieces, i) =>
        assert(verticesOf(cut, pieces, i).forall(vertex => (cut.positions(vertex) - pieces.center(i)).norm <= pieces.radius(i)), mesh)
        assert(pieces.axis(i).norm == 0 && pieces.cutoff(i) == 1, mesh)
      }
    }
  }

  test("a mesh with bones, or crowded, stays whole") {
    assert(MeshPreparer.prepare(MeshShapes.sphere(rings = 20).onBone(0), withTangents = false, meshlets = MeshletLimits.standard).meshlets == null)
    assert(MeshPreparer.prepare(MeshShapes.fan(1_000_000), withTangents = false, meshlets = MeshletLimits.standard).meshlets == null)
  }

  test("the same bytes on every run") {
    for (((cut, _), mesh) <- prepared.zip(shapes)) {
      val again = MeshPreparer.prepare(mesh, withTangents = false, meshlets = MeshletLimits.standard)
      assert(again.meshlets.nn.firsts == cut.meshlets.nn.firsts)
      for ((a, b) <- ModelAssertions.streams(again).zip(ModelAssertions.streams(cut))) assert(a.mismatch(b) == -1, mesh)
    }
  }
}
