package me.kright.prostor.model

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena

class StreamsSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  test("a vertex takes 12 + 16 + 4 bytes, an index 2 or 4") {
    assert(PositionStream.allocate(10).memory.byteSize == 120)
    assert(SurfaceStream.allocate(10).memory.byteSize == 160)
    assert(ColorStream.allocate(10).memory.byteSize == 40)
    assert(IndexStream.allocate(indexCount = 10, vertexCount = 65536).memory.byteSize == 20)
    assert(IndexStream.allocate(indexCount = 10, vertexCount = 65537).memory.byteSize == 40)
  }

  test("neighbours in a stream do not touch each other") {
    val positions = PositionStream.allocate(3)
    val surface = SurfaceStream.allocate(3)
    val colors = ColorStream.allocate(3)
    for (i <- Vector(1, 0, 2)) {
      positions(i) = Pga3dPoint(i + 0.25, -i, i * 0.5)
      surface.setUv(i, i, -i)
      surface.setNormal(i, Pga3dVector.x)
      surface.setTangent(i, -Pga3dVector.y, if (i == 1) -1.0 else 1.0)
      colors.set(i, LinearColor(i / 5.0, 0, 1), alpha = 0.2)
    }

    for (i <- 0 until 3) {
      assert(positions(i) == Pga3dPoint(i + 0.25, -i, i * 0.5))
      assert((surface.u(i), surface.v(i)) == (i.toDouble, -i.toDouble))
      assert(surface.normal(i) == Pga3dVector.x)
      assert(surface.tangent(i) == -Pga3dVector.y)
      assert(surface.bitangentSign(i) == (if (i == 1) -1.0 else 1.0))
      assert(colors.color(i) == LinearColor(i / 5.0, 0, 1))
      assert(colors.alpha(i) == 0.2)
    }
  }

  test("a color outside of 0..1 is clamped") {
    val colors = ColorStream.allocate(1)
    colors.set(0, LinearColor(-1, 2, Double.NaN), alpha = 1e9)

    assert(colors.color(0) == LinearColor(0, 1, 0))
    assert(colors.alpha(0) == 1.0)
  }

  test("16-bit indices reach 65535 and refuse what would be cut") {
    val indices = IndexStream.allocate(indexCount = 2, vertexCount = 65536)
    indices(1) = 65535
    assert(indices(1) == 65535)

    for (wild <- Vector(-1, 65536, 65537, Int.MinValue)) {
      val error = intercept[IllegalArgumentException](indices(0) = wild)
      assert(error.getMessage.nn.contains(s"index 0 is $wild"))
    }
    assert(indices(0) == 0)
  }

  test("32-bit indices keep every number") {
    val indices = IndexStream.allocate(indexCount = 1, vertexCount = 100_000)
    indices(0) = 99_999
    assert(indices(0) == 99_999)
  }

  test("memory that cuts an element is refused, an element outside is out of bounds") {
    intercept[IllegalArgumentException](PositionStream(Arena.ofAuto().allocate(13)))
    intercept[IllegalArgumentException](SurfaceStream(Arena.ofAuto().allocate(24)))
    intercept[IllegalArgumentException](IndexStream(Arena.ofAuto().allocate(6), wide = true))
    intercept[IndexOutOfBoundsException](PositionStream.allocate(2).x(2))
    intercept[IndexOutOfBoundsException](PositionStream.allocate(2).x(-1))
  }
}
