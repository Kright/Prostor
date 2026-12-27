package me.kright.prostor.model

import me.kright.gametools.pga3d.Pga3dPoint
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

class MeshletsSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto().nn

  private val plain = SolidMesh.sphere("ball", radius = 1)

  /** a piece for each count of triangles */
  private def pieces(first: Int, triangles: Int*): MeshletStream = {
    val made = MeshletStream.allocate(triangles.size)
    val firsts = triangles.scanLeft(first)((sum, count) => sum + 3 * count)
    for (i <- triangles.indices) {
      made.setBall(i, Pga3dPoint(0, 0, 0), 1)
      made.setCone(i, 0, 0, 127, 127)
      made.setRange(i, firsts(i), 3 * triangles(i))
    }
    made
  }

  private def cut(meshlets: Meshlets, bones: BoneStream | Null = null): Mesh =
    new Mesh(plain.name, plain.positions, plain.surface, plain.hasTangents, plain.colors, plain.indices, plain.lods, bones = bones, meshlets = meshlets)

  private val all = plain.lods(0).indexCount / 3

  test("what is written of a piece is read") {
    val stream = MeshletStream.allocate(2)
    stream.setBall(1, Pga3dPoint(1, -2, 0.5), 0.25)
    stream.setCone(1, -127, 0, 127, 64)
    stream.setRange(1, 300, 33)
    assert(stream.size == 2 && stream.center(1) == Pga3dPoint(1, -2, 0.5) && stream.radius(1) == 0.25)
    assert(stream.axis(1).x == -1 && stream.axis(1).y == 0 && stream.axis(1).z == 1 && stream.cutoff(1) == 64 / 127.0)
    assert(stream.firstIndex(1) == 300 && stream.indexCount(1) == 33)
    assert(stream.radius(0) == 0 && stream.indexCount(0) == 0)
  }

  test("the narrowest triangle of a piece is found, one without area among them, and one with two corners at one place is none") {
    val positions = PositionStream.allocate(6)
    for ((place, i) <- Seq(Pga3dPoint(0, 0, 0), Pga3dPoint(4, 0, 0), Pga3dPoint(1, 0, 0.5), Pga3dPoint(1, 3, 0), Pga3dPoint(2, 0, 0), Pga3dPoint(0, 0, 0)).zipWithIndex) positions(i) = place
    val triangles = Seq(0, 1, 2, 0, 1, 3, 0, 5, 1, 0, 1, 4)
    val indices = IndexStream.allocate(triangles.size, 6)
    for ((vertex, i) <- triangles.zipWithIndex) indices(i) = vertex
    val stream = pieces(0, 2, 1, 1)
    assert(stream.narrowest(0) == 0)
    stream.measureNarrowest(positions, indices)
    assert(stream.narrowest(0) <= 0.5 && stream.narrowest(0) > 0.499 && stream.narrowest(1) > 1e30 && stream.narrowest(2) == 0)
    assert(stream.firstIndex(1) == 6 && stream.indexCount(1) == 3)
  }

  test("the pieces of a version are all of its triangles, and go with the mesh in other colours") {
    val meshlets = new Meshlets(pieces(0, 5, all - 5), ArraySeq(0, 2))
    val mesh = cut(meshlets)
    assert(meshlets.first(0) == 0 && meshlets.count(0) == 2)
    assert(mesh.colored((_, _) => LinearColor(1, 0, 0)).meshlets.nn eq meshlets)
    assert(plain.meshlets == null)
  }

  test("pieces that leave triangles out, take one twice or have other versions are refused by the name of the mesh") {
    for (wrong <- Seq(
      new Meshlets(pieces(0, 5, all - 6), ArraySeq(0, 2)),
      new Meshlets(pieces(3, 5, all - 6), ArraySeq(0, 2)),
      new Meshlets(pieces(0, 5, all - 5), ArraySeq(0, 1)),
      new Meshlets(pieces(0, 5, all - 5), ArraySeq(0, 1, 2)))) {
      assert(intercept[IllegalArgumentException](cut(wrong)).getMessage.nn.contains("mesh 'ball'"))
    }
  }

  test("a mesh with vertices elsewhere, or joined of several, is not cut, whatever it was made of") {
    val mesh = cut(new Meshlets(pieces(0, all), ArraySeq(0, 1)))
    for (made <- Seq(mesh.transformed(Placement.at(1, 0, 0).toMatrix), Mesh.joined("two", mesh, mesh), Mesh.ofVersions("versions", (mesh, 0.0), (mesh, 1.0)), mesh.onBone(0))) {
      assert(made.meshlets == null, made)
    }
  }

  test("a piece whose ball is no ball is refused") {
    for ((center, radius) <- Seq((Pga3dPoint(0, Double.NaN, 0), 1.0), (Pga3dPoint(0, 0, Double.PositiveInfinity), 1.0), (Pga3dPoint(0, 0, 0), -1.0), (Pga3dPoint(0, 0, 0), Double.NaN))) {
      val wrong = pieces(0, all)
      wrong.setBall(0, center, radius)
      assert(intercept[IllegalArgumentException](cut(new Meshlets(wrong, ArraySeq(0, 1)))).getMessage.nn.contains("mesh 'ball', lod 0: its meshlet 0 has the ball"))
    }
  }

  test("a mesh that bends has no pieces") {
    val bones = plain.onBone(0).bones
    assert(intercept[IllegalArgumentException](cut(new Meshlets(pieces(0, all), ArraySeq(0, 1)), bones)).getMessage.nn.contains("bones"))
  }
}
