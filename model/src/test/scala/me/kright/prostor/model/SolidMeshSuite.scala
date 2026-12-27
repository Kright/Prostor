package me.kright.prostor.model

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

class SolidMeshSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val brick = Pga3dAABB(Pga3dPoint(-1, 0, 2), Pga3dPoint(3, 2, 5))

  /** by the theorem of Gauss: positive only if fronts are outside */
  private def volumeOf(mesh: Mesh): Double = {
    mesh.triangles(lod = 0).toArray.map(t => t.a.toVectorUnsafe.antiDotI(Pga3dVector.crossRightHanded(t.b.toVectorUnsafe, t.c.toVectorUnsafe)) / 6).sum
  }

  private def requireLitAsItLies(mesh: Mesh, leastCos: Double): Unit = {
    mesh.triangles(lod = 0).toArray.zipWithIndex.foreach { (triangle, t) =>
      val facing = Pga3dVector.crossRightHanded(triangle.ab, triangle.ac).normalizedByNorm
      for (corner <- 0 until 3) assert(facing.antiDotI(mesh.surface.normal(mesh.indices(3 * t + corner))) > leastCos, s"$mesh, triangle $t")
    }
  }

  test("a box is closed, faces outwards, and is lit flat") {
    val mesh = SolidMesh.box("brick", brick)
    assert(mesh.box == brick)
    assert(Math.abs(volumeOf(mesh) - 4 * 2 * 3) < 1e-6)
    requireLitAsItLies(mesh, leastCos = 0.9999)
  }

  test("uv of a box are metres, and the top of a texture is up on its sides") {
    val mesh = SolidMesh.box("brick", brick)
    for (t <- 0 until 12) {
      val corners = Seq.tabulate(3)(corner => mesh.indices(3 * t + corner))
      for (a <- corners; b <- corners if a < b) {
        val inMetres = (mesh.positions(a) - mesh.positions(b)).norm
        assert(Math.abs(Math.hypot(mesh.surface.u(a) - mesh.surface.u(b), mesh.surface.v(a) - mesh.surface.v(b)) - inMetres) < 1e-6)
        val isSide = Math.abs(mesh.surface.normal(a).y) < 0.5
        if (isSide) assert(Math.abs(mesh.positions(a).y - mesh.positions(b).y - (mesh.surface.v(b) - mesh.surface.v(a))) < 1e-6)
      }
    }
  }

  test("a cylinder stands around x, and its side is lit as a round one") {
    val mesh = SolidMesh.cylinder("wheel", radius = 0.3, length = 0.2, sides = 64)
    assert(Math.abs(volumeOf(mesh) / (Math.PI * 0.3 * 0.3 * 0.2) - 1) < 0.002)
    assert(Math.abs(mesh.box.max.x - 0.1) < 1e-6 && Math.abs(mesh.box.max.y - 0.3) < 1e-6)
    requireLitAsItLies(mesh, leastCos = Math.cos(2 * Math.PI / 64))
    for (i <- 0 until 4 * 64) {
      val outwards = Pga3dVector(0, mesh.positions(i).y, mesh.positions(i).z).normalizedByNorm
      assert(outwards.antiDotI(mesh.surface.normal(i)) > 0.99999)
    }
  }

  test("a cone stands around y from its foot to its top, a point too, and is lit as a round one") {
    for ((radius, toRadius) <- Seq((0.3, 0.1), (0.1, 0.3), (0.2, 0.2), (0.3, 0.0), (0.0, 0.3))) {
      val mesh = SolidMesh.cone("post", radius, toRadius, y = 0.5, toY = 2.5, sides = 64)
      val expected = Math.PI * 2 / 3 * (radius * radius + radius * toRadius + toRadius * toRadius)
      assert(Math.abs(volumeOf(mesh) / expected - 1) < 0.002, s"$radius to $toRadius")
      assert(Math.abs(mesh.box.min.y - 0.5) < 1e-6 && Math.abs(mesh.box.max.y - 2.5) < 1e-6)
      requireLitAsItLies(mesh, leastCos = Math.cos(2 * Math.PI / 64))
      for (triangle <- mesh.triangles(lod = 0).toArray) assert(Pga3dVector.crossRightHanded(triangle.ab, triangle.ac).norm > 1e-6)
    }
  }

  test("a sphere is closed and round, and its texture is upright") {
    val mesh = SolidMesh.sphere("ball", radius = 2, rings = 48)
    assert(Math.abs(volumeOf(mesh) / (Math.PI * 4 / 3 * 8) - 1) < 0.005)
    for (i <- 0 until mesh.positions.size) {
      val outwards = mesh.positions(i).toVectorUnsafe * 0.5
      assert(Math.abs(outwards.norm - 1) < 1e-6 && outwards.antiDotI(mesh.surface.normal(i)) > 0.99999)
      assert(Math.abs(mesh.surface.v(i) - 2 * Math.acos(Math.clamp(outwards.y, -1.0, 1.0))) < 1e-3)
    }
  }

  test("a bar goes from one point to another in any direction, a slab of a side view along x") {
    for (way <- Seq(Pga3dVector(0, 2, 0), Pga3dVector(0, -2, 0), Pga3dVector(2, 0, 0), Pga3dVector(0, 0, 2), Pga3dVector(1, 1, -1))) {
      val mesh = SolidMesh.bar("pillar", Pga3dPoint(1, 2, 3), Pga3dPoint(1, 2, 3) + way, thickness = 0.1)
      assert(Math.abs(volumeOf(mesh) - 0.01 * way.norm) < 1e-6, way)
      requireLitAsItLies(mesh, leastCos = 0.9999)
    }
    val wedge = SolidMesh.alongX("wedge", halfWidth = 0.5)((-1, 0), (1, 0), (-1, 2))
    assert(Math.abs(volumeOf(wedge) - 2) < 1e-6 && Math.abs(wedge.box.max.x - 0.5) < 1e-6)
    requireLitAsItLies(wedge, leastCos = 0.9999)
  }

  test("a pane looks where its corners go counter-clockwise, uv in metres from its lower edge up") {
    val mesh = SolidMesh.pane("sign", Pga3dPoint(-1, 1, 0), Pga3dPoint(1, 1, 0), Pga3dPoint(1, 4, 0), Pga3dPoint(0, 5, 0), Pga3dPoint(-1, 4, 0))
    assert(mesh.triangles(lod = 0).toArray.map(it => Pga3dVector.crossRightHanded(it.ab, it.ac).z / 2).sum == 7)
    for (i <- 0 until 5) {
      assert(mesh.surface.normal(i).z > 0.9999)
      assert(Math.abs(mesh.surface.u(i) - (mesh.positions(i).x + 1)) < 1e-6 && Math.abs(mesh.surface.v(i) - (1 - mesh.positions(i).y)) < 1e-6)
    }
  }

  test("a pane and an end whose first three corners lie in one line are lit as flat ones, and their uv are metres") {
    val sign = SolidMesh.pane("sign", Pga3dPoint(0, 0, 0), Pga3dPoint(0.1, 0, 0), Pga3dPoint(0.3, 0, 0), Pga3dPoint(0.3, 0, -1), Pga3dPoint(0, 0, -1))
    for (i <- 0 until 5) {
      assert(sign.surface.normal(i).y > 0.9999)
      assert(Math.abs(sign.surface.u(i) - sign.positions(i).x) < 1e-6 && Math.abs(sign.surface.v(i) - sign.positions(i).z) < 1e-6)
    }
    val slab = SolidMesh.alongX("slab", halfWidth = 2)((-1, 0), (1, 0), (1, 0.4), (0.1, 0.4), (-1, 0.4))
    for (i <- 4 * 5 until slab.positions.size) assert(slab.surface.normal(i).x * slab.positions(i).x > 1.9999)
  }

  private def oval(z: Double, halfWidth: Double, halfHeight: Double, sides: Int = 32): ArraySeq[Pga3dPoint] = ArraySeq.tabulate(sides) { i =>
    val angle = 2 * Math.PI * i / sides
    Pga3dPoint(halfWidth * Math.cos(angle), halfHeight * Math.sin(angle), z)
  }

  test("a skin over outlines is closed, faces outwards whichever way they go around, and is lit smoothly") {
    val outlines = (0 to 24).map(i => Math.PI * i / 24).map(angle => oval(-2 * Math.cos(angle), 1.5 * Math.sin(angle), Math.sin(angle), sides = 48)).to(ArraySeq)
    for (around <- Seq(outlines, outlines.reverse, outlines.map(_.reverse))) {
      val mesh = SolidMesh.loft("egg", around)
      assert(Math.abs(volumeOf(mesh) / (4 * Math.PI / 3 * 2 * 1.5) - 1) < 0.02)
      for (i <- 0 until mesh.positions.size) {
        val place = mesh.positions(i)
        val outwards = Pga3dVector(place.x / 2.25, place.y, place.z / 4).normalizedByNorm
        assert(outwards.antiDotI(mesh.surface.normal(i)) > 0.98, place)
      }
    }
  }

  test("a skin of two flat outlines has flat ends, and one that ends in a point has none there") {
    val post = SolidMesh.loft("post", ArraySeq(oval(0, 1, 1), oval(3, 1, 1)))
    assert(Math.abs(volumeOf(post) / (3 * Math.PI) - 1) < 0.01)
    requireLitAsItLies(post, leastCos = 0.99)
    val nose = SolidMesh.loft("nose", ArraySeq(oval(0, 1, 1), oval(3, 0, 0)))
    assert(Math.abs(volumeOf(nose) / Math.PI - 1) < 0.01)
    assert(nose.triangles(lod = 0).toArray.forall(it => Pga3dVector.crossRightHanded(it.ab, it.ac).norm > 1e-4))
  }

  test("a point or an outline given twice is a sharp edge") {
    val square = ArraySeq(Pga3dPoint(1, 1, 0), Pga3dPoint(-1, 1, 0), Pga3dPoint(-1, -1, 0), Pga3dPoint(1, -1, 0))
    def at(z: Double, outline: ArraySeq[Pga3dPoint]): ArraySeq[Pga3dPoint] = outline.map(p => Pga3dPoint(p.x, p.y, z))
    val sharp = SolidMesh.loft("box", ArraySeq(at(0, square.flatMap(p => Seq(p, p))), at(2, square.flatMap(p => Seq(p, p)))))
    assert(Math.abs(volumeOf(sharp) - 8) < 1e-6)
    requireLitAsItLies(sharp, leastCos = 0.9999)
    val steps = SolidMesh.loft("steps", ArraySeq(oval(0, 1, 1), oval(1, 1, 1), oval(1, 1, 1), oval(1, 0.5, 0.5), oval(1, 0.5, 0.5), oval(2, 0.5, 0.5)))
    requireLitAsItLies(steps, leastCos = 0.99)
  }

  test("a skin that goes over into itself is a torus, and its uv are metres") {
    val outlines = ArraySeq.tabulate(96) { i =>
      val angle = 2 * Math.PI * i / 96
      oval(0, 0.5, 0.5, sides = 24).map(p => Pga3dPoint((4 + p.x) * Math.cos(angle), (4 + p.x) * Math.sin(angle), p.y))
    }
    val torus = SolidMesh.loft("torus", outlines, isRing = true)
    assert(Math.abs(volumeOf(torus) / (2 * Math.PI * 4 * Math.PI * 0.25) - 1) < 0.02)
    requireLitAsItLies(torus, leastCos = Math.cos(2 * Math.PI / 24))
    val last = torus.positions.size - 1
    assert(Math.abs(torus.surface.u(last) - Math.PI) < 0.02 && Math.abs(torus.surface.v(last) - 8 * Math.PI) < 0.1)
  }

  test("shapes that cannot be are refused by their names") {
    for (make <- Seq[() => Mesh](() => SolidMesh.cone("thing", 0, 0, 0, 1), () => SolidMesh.cone("thing", 1, 1, 1, 1), () => SolidMesh.sphere("thing", 0),
      () => SolidMesh.pane("thing", Pga3dPoint(0, 0, 0), Pga3dPoint(1, 0, 0)), () => SolidMesh.loft("thing", ArraySeq(oval(0, 1, 1))),
      () => SolidMesh.loft("thing", ArraySeq(oval(0, 1, 1), oval(1, 1, 1, sides = 5))))) {
      assert(intercept[IllegalArgumentException](make()).getMessage.nn.contains("mesh 'thing' is "))
    }
  }

  test("outlines of unlike numbers of points are refused by the name of the mesh") {
    val outline = ArraySeq(Pga3dPoint(0, 0, 0), Pga3dPoint(0, 0, 1), Pga3dPoint(1, 0, 0))
    assert(intercept[IllegalArgumentException](SolidMesh.between("roof", outline, outline.take(2))).getMessage.nn.contains("mesh 'roof' is between outlines of 3 and 2"))
  }
}
