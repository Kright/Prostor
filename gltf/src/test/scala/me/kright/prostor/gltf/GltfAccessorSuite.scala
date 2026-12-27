package me.kright.prostor.gltf

import me.kright.prostor.gltf.json.GltfFile

import java.nio.charset.StandardCharsets.UTF_8
import scala.util.Random

class GltfAccessorSuite extends GltfSuite {
  private val place = GltfPlace("test.gltf")

  private val ranges = Map(
    ComponentType.Byte -> (-128L, 127L, 127.0),
    ComponentType.UnsignedByte -> (0L, 255L, 255.0),
    ComponentType.Short -> (-32768L, 32767L, 32767.0),
    ComponentType.UnsignedShort -> (0L, 65535L, 65535.0),
    ComponentType.UnsignedInt -> (0L, 4294967295L, 1.0))

  test("every component type, width, stride and offset gives the numbers written, normalized ones by the formulas of the specification") {
    val random = Random(42)
    for {
      component <- ComponentType.values
      kind <- Vector("SCALAR", "VEC2", "VEC3", "VEC4")
      normalized <- Vector(false, true)
      padding <- Vector(None, Some(0), Some(component.size), Some(16 * component.size))
      offset <- Vector(0, component.size, 12)
    } {
      val width = GltfBuilder.widths(kind)
      val extremes = ranges.get(component).fold(Array(-1e30, 1e30))(range => Array(range._1.toDouble, range._2.toDouble))
      val values = Array.tabulate(width * 7)(i => if (i < 2 && i < width * 7) extremes(i) else random.between(0, 127).toDouble)
      val builder = GltfBuilder()
      val index = builder.accessor(kind, component, values, normalized, padding.map(_ + width * component.size), offset)
      val accessor = accessors(builder).read(index, place, kind)

      val expected = values.map { value =>
        if (component == ComponentType.Float) value.toFloat.toDouble
        else if (normalized) Math.max(value / ranges(component)._3, -1.0) else value
      }
      val read = Array.tabulate(values.length)(i => accessor(i / width, i % width))
      assert(accessor.count == 7 && accessor.width == width)
      assert(read.sameElements(expected), s"$component $kind normalized $normalized padding $padding offset $offset")
    }
  }

  test("an accessor without a buffer view is zeros") {
    val builder = GltfBuilder()
    builder.view(Array[Byte](1, 2, 3, 4))
    val index = builder.declare(""""componentType":5126,"count":5,"type":"VEC3"""")
    val accessor = accessors(builder).read(index, place, "VEC3")
    assert((0 until 15).forall(i => accessor(i / 3, i % 3) == 0.0))
  }

  test("a sparse accessor replaces elements, over a buffer view with a stride or over zeros, by indices of each type") {
    for {
      indexType <- Vector(ComponentType.UnsignedByte, ComponentType.UnsignedShort, ComponentType.UnsignedInt)
      isStored <- Vector(true, false)
    } {
      val builder = GltfBuilder()
      val stored = Array.tabulate(12)(i => if (isStored) 100.0 + i else 0.0)
      val indices = builder.view(GltfBuilder.packed(1, indexType, Array(1, 3), indexType.size, offset = 2 * indexType.size))
      val values = builder.view(GltfBuilder.packed(3, ComponentType.Short, Array(7, 8, 9, -1, -2, -3), stride = 6, offset = 4))
      val sparse = s""","sparse":{"count":2,"indices":{"bufferView":$indices,"byteOffset":${2 * indexType.size},""" +
        s""""componentType":${indexType.code}},"values":{"bufferView":$values,"byteOffset":4}}"""
      val index =
        if (isStored) builder.accessor("VEC3", ComponentType.Short, stored, stride = Some(8), sparse = sparse)
        else builder.declare(s""""componentType":5122,"count":4,"type":"VEC3"$sparse""")

      val accessor = accessors(builder).read(index, place, "VEC3")
      val expected = stored.patch(3, Array(7.0, 8.0, 9.0), 3).patch(9, Array(-1.0, -2.0, -3.0), 3)
      assert(Array.tabulate(12)(i => accessor(i / 3, i % 3)).sameElements(expected), s"$indexType stored $isStored")
    }
  }

  private def accessors(builder: GltfBuilder): GltfAccessors = {
    val file = GltfJson.parse[GltfFile](builder.embedded(""), place)
    GltfAccessors(file, GltfBytes(file, GltfFolder(directory), binary = None))
  }
}
