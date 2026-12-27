package me.kright.prostor.vulkan.struct

import me.kright.gametools.matrix.Matrix4d
import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dPoint, Pga3dRotor, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, MemorySegment, ValueLayout}
import java.nio.{ByteBuffer, ByteOrder}

class GpuStructWriteSuite extends AnyFunSuite {
  private val range = Range(first = 3, count = 4)
  private val point = PointRecord(Pga3dPoint(1, 2, 3), radius = 4.5f)
  private val nested = Nested(before = 1.5f, range, x = 2.5f, point, after = Range(5, 6), again = Range(7, 8))

  type Alias = PointRecord

  test("what is written is read back") {
    assertReadBack(ObjectRecord(IVec3(-1, 2, 3), 4, Pga3dVector(0.5, 0.25, 0.125), 2.5f, Pga3dRotor(1, 2, 3, 4)))
    assertReadBack(Scalars(1.5f, -2, UInt(-1), 4.5f))
    assertReadBack(Vectors(Uv(1, 2), IVec2(3, 4), LinearRgb(5, 6, 7), 8, IVec3(9, 10, 11), 12, Pga3dPlane(13, 14, 15, 16), IVec4(17, 18, 19, 20)))
    assertReadBack(NestedTwice(nested, range, Pad(), point))
    assertReadBack(Material(GpuHandle(1), GpuHandle(2), GpuHandle(3), GpuHandle(4)))
    assertReadBack(CullPush(GpuAddress(0x123456789abcdefL), GpuOutput(-2L), GpuOutput(3L), total = 4))
    assertReadBack(TreeNode(GpuAddress(16L), 1, 2))
    assertReadBack(ForeignPush(1, Pad(), GpuUntypedAddress(0x123456789abcdefL)))
    assertReadBack[Alias](point)
    assertReadBack(7)
    assertReadBack(7.5f)
    assertReadBack(UInt(-7))
  }

  test("every byte is where std430 has it, from an offset that is not zero; padding is zero and nothing is touched around") {
    val untouched = 0x7f.toByte
    val offset = 32
    val size = GpuStruct.sizeOf[Padded]
    val segment = Arena.ofAuto().nn.allocate(offset + size + 16L, 16).nn.fill(untouched).nn
    GpuStruct.write(Padded(1.5f, Pad(), LinearRgb(2, 3, 4), Pad(), 5, Pad(), Uv(6, 7), 8, Pad()), segment, offset)

    val expected = ByteBuffer.allocate(offset + size + 16).nn.order(ByteOrder.nativeOrder()).nn
    java.util.Arrays.fill(expected.array, untouched)
    java.util.Arrays.fill(expected.array, offset, offset + size, 0.toByte)
    expected.putFloat(offset, 1.5f).nn.putFloat(offset + 16, 2).nn.putFloat(offset + 20, 3).nn.putFloat(offset + 24, 4)
    expected.putInt(offset + 32, 5).nn.putFloat(offset + 40, 6).nn.putFloat(offset + 44, 7).nn.putInt(offset + 48, 8)
    assert(segment.toArray(ValueLayout.JAVA_BYTE).nn.toSeq == expected.array.nn.toSeq)
  }

  test("a matrix is written by columns, an affine by rows") {
    val rows = Array.tabulate(16)(_.toDouble)
    val affine = Affine3x4(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)
    val array = allocate[Matrices](1)
    array(0) = Matrices(scale = 1, mesh = 2, Uv(3, 4), Mat4(Matrix4d(rows)), affine)
    val floats = array.segment.toArray(ValueLayout.JAVA_FLOAT).nn
    assert(floats.slice(4, 9).toSeq == Seq(0f, 4f, 8f, 12f, 1f))
    assert(floats.slice(20, 32).toSeq == Seq.tabulate(12)(_.toFloat))
    assert(array(0).toClip.matrix.data.toSeq == rows.toSeq)
    assert(array(0).affine == affine)
  }

  test("arrays of numbers, vectors, structs and arrays") {
    val planes = Array.tabulate(6)(i => Pga3dPlane(i, i + 0.25, i + 0.5, i + 0.75))
    val array = allocate[Arrays](1)
    array(0) = Arrays(
      planes = FixedArray(planes),
      weights = FixedArray(Array(1f, 2f, 3f)),
      x = 4,
      uvs = FixedArray(Array(Uv(5, 6), Uv(7, 8))),
      ranges = FixedArray(Array(range, Range(9, 10), Range(11, 12))),
      pad = Pad(),
      points = FixedArray(Array(point, PointRecord(Pga3dPoint(-1, -2, -3), 14))),
      table = FixedArray(Array.tabulate(3)(i => FixedArray[Int, 4](Array.tabulate(4)(k => i * 4 + k)))))
    val back = array(0)
    assert(back.planes.elements.toSeq == planes.toSeq)
    assert(back.weights.elements.toSeq == Seq(1f, 2f, 3f))
    assert(back.uvs.elements.toSeq == Seq(Uv(5, 6), Uv(7, 8)))
    assert(back.ranges.elements.toSeq == Seq(range, Range(9, 10), Range(11, 12)))
    assert(back.points.elements(1).radius == 14f)
    assert(back.table.elements.flatMap(_.elements).toSeq == Seq.range(0, 12))
  }

  test("an array of another length is refused") {
    intercept[IllegalArgumentException](FixedArray[Float, 3](Array(1f, 2f)))
  }

  test("a GpuArray keeps its elements apart and does not write past its end") {
    val array = allocate[PointRecord](3)
    array.setAll(i => PointRecord(Pga3dPoint(i, 0, 0), i.toFloat))
    array(1) = point
    assert(Seq.tabulate(3)(i => array(i)) == Seq(PointRecord(Pga3dPoint(0, 0, 0), 0), point, PointRecord(Pga3dPoint(2, 0, 0), 2)))
    intercept[IndexOutOfBoundsException] { array(3) = point }
  }

  test("a GpuArray over a longer segment ends at its size, and one longer than its segment is refused") {
    val segment = Arena.ofAuto().nn.allocate(3 * 16, 16).nn
    val array = new GpuArray[PointRecord](segment, size = 2)
    intercept[IndexOutOfBoundsException] { array(2) = point }
    intercept[IndexOutOfBoundsException] { new GpuArray[PointRecord](segment, size = 4) }
    assert(segment.toArray(ValueLayout.JAVA_BYTE).nn.forall(_ == 0))
  }

  test("arguments are evaluated once, in the order they are written, and all before the first write") {
    val array = allocate[Nested](1)
    var order = Seq.empty[Int]
    def next(x: Int): Int = {
      order :+= x
      assert(array(0).before == 0f)
      x
    }

    array(0) = Nested(next(1).toFloat, Range(next(2), next(3)), next(4).toFloat, PointRecord(Pga3dPoint(next(5), next(6), next(7)), next(8).toFloat), range,
       Range(next(9), next(10)))
    assert(order == Seq.range(1, 11) && array(0) == Nested(1, Range(2, 3), 4, PointRecord(Pga3dPoint(5, 6, 7), 8), range, Range(9, 10)))

    order = Seq.empty
    array(0) = nested.copy(before = 0)
    array(0) = Nested(again = Range(next(1), next(2)), x = next(3).toFloat, before = next(4).toFloat,
      after = Range(count = next(5), first = next(6)), point = point, range = range)
    assert(order == Seq.range(1, 7) && array(0) == Nested(4, range, 3, point, Range(first = 6, count = 5), Range(1, 2)))
  }

  test("an element may be made of what it was itself, also in a bulk write") {
    val array = allocate[Range](2)
    array.setAll(i => Range(i, i + 10))
    array(0) = Range(array(0).count, array(0).first)
    assert(array(0) == Range(10, 0))
    array.setAll(i => Range(first = array(i).count, count = array(i).first))
    assert(Seq(array(0), array(1)) == Seq(Range(0, 10), Range(11, 1)))
  }

  test("the code of a class that has some is run, and so is an `apply` of one's own") {
    val array = allocate[Checked](1)
    array(0) = Checked(1)
    assert(intercept[IllegalArgumentException] { array(0) = Checked(-1) }.getMessage == "requirement failed: x = -1")
    assert(intercept[IllegalArgumentException] { array(0) = new Checked(-2) }.getMessage == "requirement failed: x = -2")
    assert(array(0) == Checked(1))

    val sums = allocate[Summed](1)
    sums(0) = Summed(1, 2, 3)
    assert(sums(0) == new Summed(6))
    val inherited = allocate[Inherited](1)
    val before = InheritedCode.runs
    inherited(0) = Inherited(1)
    assert(InheritedCode.runs == before + 1)
  }

  test("a value class, whose method has the name of its field") {
    val array = allocate[Scaled](2)
    val made = Scaled(3)
    array(0) = made
    array(1) = Scaled(made.x(2))
    assert(Seq(array(0).x, array(1).x) == Seq(3f, 6f))
  }

  private inline def assertReadBack[T: GpuStruct](value: T)(using CanEqual[T, T]): Unit = {
    val array = allocate[T](1)
    array(0) = value
    assert(array(0) == value)
  }

  private def allocate[T: GpuStruct](size: Int): GpuArray[T] = GpuArray.allocate[T](size)(using Arena.ofAuto().nn)
}
