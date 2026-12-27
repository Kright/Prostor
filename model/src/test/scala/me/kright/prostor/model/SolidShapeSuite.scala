package me.kright.prostor.model

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

class SolidShapeSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val sizes = ArraySeq(Pga3dVector(1, 1, 1), Pga3dVector(12, 2.4, 0.3), Pga3dVector(0.2, 3, 0.1), Pga3dVector(30, 0.01, 20))

  /** by what it encloses, the box being 1 */
  private val shares = Map[SolidShape, Double](SolidShape.Box -> 1.0, SolidShape.Ramp -> 0.5, SolidShape.Cylinder -> Math.PI / 4, SolidShape.Cone -> Math.PI / 12, SolidShape.Ball -> Math.PI / 6)

  test("each shape fills the box of its size, stands on zero, is closed and faces outwards") {
    for (shape <- SolidShape.values; size <- sizes) {
      val mesh = shape.mesh("shape", size)
      val (box, expected) = (mesh.box, SolidShape.boxOf(size))
      assert((box.min - expected.min).norm < 1e-5 && (box.max - expected.max).norm < 1e-5, s"$shape of $size: $box")

      val triangles = mesh.triangles(lod = 0).toArray
      val volume = triangles.map(t => t.a.toVectorUnsafe.antiDotI(Pga3dVector.crossRightHanded(t.b.toVectorUnsafe, t.c.toVectorUnsafe)) / 6).sum
      val share = volume / (size.x * size.y * size.z)
      assert(share < shares(shape) * 1.0001 && share > shares(shape) * 0.96, s"$shape of $size")

      val areas = triangles.map(t => Pga3dVector.crossRightHanded(t.ab, t.ac)).foldLeft(Pga3dVector.zero)(_ + _)
      assert(areas.norm < 1e-3 * size.norm * size.norm, s"$shape of $size has a hole")
    }
  }

  test("normals are those of the stretched shape, and not stretched ones") {
    for (shape <- SolidShape.values; size <- sizes) {
      val mesh = shape.mesh("shape", size)
      for (i <- 0 until mesh.positions.size) {
        val (place, normal) = (mesh.positions(i).toVectorUnsafe, mesh.surface.normal(i))
        val round = Pga3dVector(4 * place.x / (size.x * size.x), 0, 4 * place.z / (size.z * size.z))
        val expected = shape match {
          case SolidShape.Ball => Some(round + Pga3dVector(0, 4 * (place.y - size.y / 2) / (size.y * size.y), 0))
          case SolidShape.Cylinder if Math.abs(normal.y) < 0.5 => Some(round)
          case SolidShape.Cone if normal.y > 0 && place.y < size.y / 2 => Some(round + Pga3dVector(0, 1 / size.y, 0))
          case _ => None
        }
        for (outwards <- expected) assert(outwards.normalizedByNorm.antiDotI(normal) > 0.9999, s"$shape of $size at $place")
      }
    }
  }

  test("a flat face is lit flat, and its uv are metres from a corner of it") {
    for (shape <- Seq(SolidShape.Box, SolidShape.Ramp); size <- sizes) {
      val mesh = shape.mesh("shape", size)
      mesh.triangles(lod = 0).toArray.zipWithIndex.foreach { (triangle, t) =>
        val facing = Pga3dVector.crossRightHanded(triangle.ab, triangle.ac).normalizedByNorm
        val corners = Seq.tabulate(3)(corner => mesh.indices(3 * t + corner))
        for (a <- corners) assert(facing.antiDotI(mesh.surface.normal(a)) > 0.9999)
        for (a <- corners; b <- corners) {
          val inPicture = Math.hypot(mesh.surface.u(a) - mesh.surface.u(b), mesh.surface.v(a) - mesh.surface.v(b))
          assert(Math.abs(inPicture - (mesh.positions(a) - mesh.positions(b)).norm) < 1e-5)
        }
      }
      for (first <- Seq(0, 4)) assert(mesh.surface.u(first) == 0 && mesh.surface.v(first) == 0)
    }
  }

  test("uv of round sides are metres along them, from the lower edge") {
    val (post, tip) = (SolidShape.Cylinder.mesh("post", Pga3dVector(2, 3, 2)), SolidShape.Cone.mesh("tip", Pga3dVector(2, 3, 2)))
    val sides = post.positions.size / 4 - 1
    assert(Math.abs(post.surface.u(sides) - 2 * Math.PI) < 0.01 && Math.abs(Math.abs(post.surface.v(sides + 1)) - 3) < 1e-6 && post.surface.v(0) == 0)
    assert(Math.abs(Math.abs(tip.surface.v(sides + 1)) - Math.hypot(1, 3)) < 1e-6)

    val ball = SolidShape.Ball.mesh("ball", Pga3dVector(4, 2, 4))
    val ofOval = 9.688448
    assert(Math.abs((0 until ball.positions.size).map(ball.surface.u(_)).max - 4 * Math.PI) < 1e-3)
    assert(Math.abs((0 until ball.positions.size).map(ball.surface.v(_)).max - ofOval / 2) < 0.01)
  }

  test("a round one has more sides the larger it is, within bounds, and a size that is none is refused") {
    val counts = Seq(0.01, 0.5, 1.0, 4.0, 1000.0).map(side => SolidShape.Cylinder.mesh("post", Pga3dVector(side, 1, side)).positions.size / 4 - 1)
    assert(counts == counts.sorted && counts.head == 16 && counts.last == 128 && counts(2) == 32, counts)
    for (size <- Seq(Pga3dVector(0, 1, 1), Pga3dVector(1, -1, 1), Pga3dVector(1, 1, Double.NaN)); shape <- SolidShape.values) {
      assert(intercept[IllegalArgumentException](shape.mesh("wall", size)).getMessage.nn.contains(s"mesh 'wall' is a $shape of"))
    }
  }
}
