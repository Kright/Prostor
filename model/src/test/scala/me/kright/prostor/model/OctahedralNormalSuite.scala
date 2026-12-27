package me.kright.prostor.model

import me.kright.gametools.pga3d.Pga3dVector
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class OctahedralNormalSuite extends AnyFunSuite {
  private val normalErrorLimit = errorLimit(1.0 / 32767, 1.0 / 32767)
  private val tangentErrorLimit = errorLimit(1.0 / 32767, 1.0 / 16383)

  private val axes = for {
    axis <- Vector(Pga3dVector.x, Pga3dVector.y, Pga3dVector.z)
    sign <- Vector(1.0, -1.0)
  } yield axis * sign

  test("axes, both poles among them, are exact") {
    for (axis <- axes; sign <- Vector(1.0, -1.0)) {
      assert(unpacked(axis) == axis)
      assert(unpackedTangent(axis, sign) == axis)
    }
  }

  test("random directions come back within a step of the format") {
    val random = Random(1)
    val directions = Vector.fill(200_000)(TestDirections.random(random))

    val normalError = directions.map(d => TestDirections.angle(d, unpacked(d))).max
    val tangentError = directions.map(d => TestDirections.angle(d, unpackedTangent(d, 1.0))).max
    info(s"the largest error of a normal is $normalError of $normalErrorLimit, of a tangent $tangentError of $tangentErrorLimit")
    assertWithinLimits(directions)
  }

  test("directions beside the poles and the seams of the map come back within a step of the format") {
    val offsets = Vector(1e-300, 1e-17, 1e-9, 1e-5, 3e-5, 1e-4).flatMap(offset => Vector(offset, -offset, 0.0, -0.0)).distinct
    val nearAxes = for (axis <- axes; dx <- offsets; dy <- offsets; dz <- offsets) yield axis + Pga3dVector(dx, dy, dz)

    val random = Random(2)
    val nearCoordinatePlanes = for (_ <- 0 until 1000; offset <- offsets; plane <- 0 until 3) yield {
      val d = TestDirections.random(random)
      Pga3dVector(if (plane == 0) offset else d.x, if (plane == 1) offset else d.y, if (plane == 2) offset else d.z)
    }

    assertWithinLimits(nearAxes ++ nearCoordinatePlanes)
  }

  test("every corner and edge of the square unpacks into a unit vector") {
    val steps = Vector(-32767, -32766, -16384, -1, 0, 1, 16384, 32766, 32767)
    for (u <- steps; v <- steps) {
      val normal = OctahedralNormal.unpack((u & 0xFFFF) | (v << 16))
      assert(Math.abs(normal.norm - 1.0) < 1e-15, s"at $u, $v")
    }
  }

  test("the length does not matter, and a vector without length is +z") {
    val direction = Pga3dVector(0.3, -0.5, -0.7)
    for (length <- Vector(1e-100, 1e-3, 1.0, 1e10)) {
      val scaled = direction * length
      assert(OctahedralNormal.pack(scaled.x, scaled.y, scaled.z) == OctahedralNormal.pack(direction.x, direction.y, direction.z))
    }
    assert(unpacked(Pga3dVector.zero) == Pga3dVector.z)
    assert(unpackedTangent(Pga3dVector.zero, -1.0) == Pga3dVector.z)
  }

  test("the sign of the bitangent does not touch the tangent") {
    val random = Random(3)
    for (_ <- 0 until 1000) {
      val tangent = TestDirections.random(random)
      val right = OctahedralNormal.packTangent(tangent.x, tangent.y, tangent.z, 1.0)
      val left = OctahedralNormal.packTangent(tangent.x, tangent.y, tangent.z, -1.0)

      assert(OctahedralNormal.unpackSign(right) == 1.0)
      assert(OctahedralNormal.unpackSign(left) == -1.0)
      assert(OctahedralNormal.unpackTangent(right) == OctahedralNormal.unpackTangent(left))
    }
  }

  /** rounding moves a point of the octahedron along its face by half a step in u and in v; a face is 1/√3 away from the centre */
  private def errorLimit(stepU: Double, stepV: Double): Double =
    Pga3dVector(stepU / 2, stepV / 2, (stepU + stepV) / 2).norm * Math.sqrt(3)

  private def unpacked(d: Pga3dVector): Pga3dVector =
    OctahedralNormal.unpack(OctahedralNormal.pack(d.x, d.y, d.z))

  private def unpackedTangent(d: Pga3dVector, sign: Double): Pga3dVector =
    OctahedralNormal.unpackTangent(OctahedralNormal.packTangent(d.x, d.y, d.z, sign))

  private def assertWithinLimits(directions: Iterable[Pga3dVector]): Unit = {
    for (d <- directions) {
      assert(TestDirections.angle(d, unpacked(d)) < normalErrorLimit, s"normal $d")
      assert(TestDirections.angle(d, unpackedTangent(d, 1.0)) < tangentErrorLimit, s"tangent $d")
    }
  }
}
