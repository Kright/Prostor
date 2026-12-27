package me.kright.prostor.model

import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

class BonesSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val rod = SolidMesh.box("rod", 0, 0, 0, 1, 0.1, 0.1)

  private def sharesOf(bones: BoneStream, i: Int): ArraySeq[(Int, Double)] = ArraySeq.tabulate(4)(k => (bones.bone(i, k), bones.share(i, k)))

  test("shares come back within half a step and are 1 together, whatever they were given as") {
    val random = new scala.util.Random(1)
    val bones = BoneStream.allocate(1)
    for (_ <- 0 until 1000) {
      val shares = ArraySeq.fill(4)(if (random.nextInt(3) == 0) 0.0 else random.nextDouble() * 5)
      if (shares.sum > 0) {
        bones.set(0, 1, shares(0), 65535, shares(1), 3, shares(2), 4, shares(3))
        val kept = sharesOf(bones, 0)
        assert(bones.isWhole(0) && Math.abs(kept.map(_._2).sum - 1) < 1e-15)
        for (k <- 0 until 4) assert(Math.abs(kept(k)._2 - shares(k) / shares.sum) <= 1.0 / 65535)
        for (k <- 0 until 4 if kept(k)._2 > 0) assert(kept(k)._1 == ArraySeq(1, 65535, 3, 4)(k))
      }
    }
  }

  test("a mesh between two bones: the share follows the place and stays within 0 and 1; one bone has all of it") {
    val stretched = rod.onBones(2, 7)(point => 2 * point.x - 0.5)
    for (i <- 0 until rod.positions.size) {
      val end = rod.positions.x(i)
      assert(sharesOf(stretched.bones.nn, i) == (if (end == 0) ArraySeq((2, 1.0), (0, 0.0), (0, 0.0), (0, 0.0)) else ArraySeq((0, 0.0), (7, 1.0), (0, 0.0), (0, 0.0))))
      assert(sharesOf(rod.onBone(300).bones.nn, i).head == (300, 1.0))
    }
    assert(sharesOf(rod.onBones(2, 7)(_ => 0.25).bones.nn, 0).take(2).map(_._1) == ArraySeq(2, 7))
    assert(stretched.positions eq rod.positions)
    assert(stretched.colored((_, _) => LinearColor.white).bones eq stretched.bones)
  }

  test("what is no share, no bone or no whole is refused, and so is a transform of a mesh with bones") {
    def refusal(body: => Unit): String = intercept[IllegalArgumentException](body).getMessage.nn

    val bones = BoneStream.allocate(rod.positions.size)
    assert(refusal(bones.set(3, 0, -1, 1, 2)) == "vertex 3: -1.0, 2.0, 0.0, 0.0 are no shares of its bones")
    assert(refusal(bones.set(3, 0, 0, 1, 0)).contains("are no shares"))
    assert(refusal(rod.onBones(0, 1)(_ => Double.NaN)).contains("are no shares"))
    assert(refusal(bones.set(3, 65536)) == "vertex 3: there is no bone 65536, they are 0 to 65535")
    assert(refusal(withBones(bones)) == "mesh 'rod': the shares of the bones of vertex 0 are not 1 together")
    assert(refusal(withBones(BoneStream.allocate(1))).contains("bones of 1 vertices"))
    assert(refusal(rod.onBone(0).transformed(Placement.id.toMatrix)).contains("transform it before"))
  }

  private def withBones(bones: BoneStream): Unit =
    new Mesh("rod", rod.positions, rod.surface, hasTangents = false, colors = null, rod.indices, rod.lods, bones = bones)

  test("joined meshes have the triangles, the surfaces and the bones of all, and white where one has no colours") {
    val red = LinearColor(1, 0, 0)
    val parts = ArraySeq(rod.onBone(0), SolidMesh.sphere("ball", 0.2).colored((_, _) => red).onBone(1), rod.onBones(1, 2)(_.x))
    val joined = Mesh.joined("arm", parts *)
    assert(joined.triangles(0).toArray.toSeq == parts.flatMap(_.triangles(0).toArray))
    var first = 0
    for (part <- parts) {
      for (i <- 0 until part.positions.size) {
        assert(sharesOf(joined.bones.nn, first + i) == sharesOf(part.bones.nn, i))
        assert(joined.surface.normal(first + i) == part.surface.normal(i) && joined.surface.u(first + i) == part.surface.u(i))
        assert(joined.colors.nn.color(first + i) == (if (part.colors != null) red else LinearColor.white) && joined.colors.nn.alpha(first + i) == 1)
      }
      first += part.positions.size
    }
    assert(joined.positions.size == first && !joined.hasTangents)
    assert(intercept[IllegalArgumentException](Mesh.joined("arm", rod, rod.onBone(0))).getMessage.nn.contains("has bones and the other has none"))
    assert(Mesh.joined("two", rod, rod.transformed(Placement.at(2, 0, 0).toMatrix)).box.max.x == 3)
  }

  test("versions made apart are one mesh, each with its own vertices, in the order of their errors") {
    val versions = ArraySeq(SolidMesh.sphere("near", 1), SolidMesh.sphere("middle", 1, rings = 4), rod)
    val mesh = Mesh.ofVersions("stand", versions(0) -> 0, versions(1) -> 0.1, versions(2) -> 0.4)
    assert(mesh.lods.map(_.error) == ArraySeq(0.0, 0.1, 0.4))
    for (i <- versions.indices) assert(mesh.triangles(i).toArray.toSeq == versions(i).triangles(0).toArray.toSeq, versions(i))
    assert(mesh.sphere.r >= versions(0).sphere.r && mesh.positions.size == versions.map(_.positions.size).sum)
    assert(intercept[IllegalArgumentException](Mesh.ofVersions("stand", versions(0) -> 0, versions(1) -> 0.4, versions(2) -> 0.1)).getMessage.nn.contains("lod 2"))
    assert(intercept[IllegalArgumentException](Mesh.ofVersions("stand", versions(0) -> 0.1)).getMessage.nn.contains("not 0"))
  }
}
