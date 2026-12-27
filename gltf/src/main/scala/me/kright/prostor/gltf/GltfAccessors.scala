package me.kright.prostor.gltf

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.gltf.json.{AccessorJson, GltfFile, SparseJson}

import java.lang.foreign.{Arena, MemorySegment}

/** Finds the elements of an accessor in the buffers. Sparse ones and those without a buffer view are written out into `arena`. */
final class GltfAccessors(file: GltfFile, bytes: GltfBytes)(using arena: Arena) {

  /** @param types those that will do, of SCALAR, VEC2, VEC3, VEC4 */
  def read(index: Int, place: GltfPlace, types: String*): GltfAccessor = {
    val json = place.element(file.accessors, index, "accessor")
    val name = s"accessor $index"
    if (!types.contains(json.`type`)) place.refuse(s"$name is ${json.`type`}, not ${types.mkString(" or ")}")
    if (json.count < 1) place.refuse(s"$name has ${json.count} elements")

    val width = GltfAccessors.widths(json.`type`)
    val component = ComponentType.of(json.componentType, place)
    val size = component.size * width
    val stride = json.bufferView.flatMap(bytes.viewJson(_, place).byteStride).getOrElse(size)
    if (stride < size) place.refuse(s"$name has elements of $size bytes, the stride of its buffer view is $stride")

    val stored = json.bufferView.map(view => elements(view, json.byteOffset, json.count, size, stride, name, place))
    val dense = json.sparse match {
      case None if stored.isDefined => stored.get
      case None => zeros(json.count, size, place)
      case Some(sparse) => replaced(stored, stride, sparse, json, size, name, place)
    }
    GltfAccessor(name, dense, json.count, width, component, json.normalized,
      stride = if (stored.isDefined && json.sparse.isEmpty) stride else size, place)
  }

  private def zeros(count: Int, size: Int, place: GltfPlace): MemorySegment =
    place.checked(arena.allocate(count.toLong * size))

  /** from the first byte of the first element to the last one of the last */
  private def elements(view: Int, offset: Long, count: Int, size: Int, stride: Int, name: String, place: GltfPlace): MemorySegment =
    bytes.slice(bytes.view(view, place), offset, (count - 1L) * stride + size, name, "buffer view", place)

  private def replaced(stored: Option[MemorySegment], stride: Int, sparse: SparseJson, json: AccessorJson, size: Int,
                       name: String, place: GltfPlace): MemorySegment = {
    val result = zeros(json.count, size, place)
    for (source <- stored; i <- 0 until json.count) {
      MemorySegment.copy(source, i.toLong * stride, result, i.toLong * size, size)
    }

    if (sparse.count < 1) place.refuse(s"$name replaces ${sparse.count} elements")
    val component = ComponentType.of(sparse.indices.componentType, place)
    if (!component.isIndex) place.refuse(s"$name, sparse indices are of type $component")

    val indices = GltfAccessor(s"$name, sparse indices",
      elements(sparse.indices.bufferView, sparse.indices.byteOffset, sparse.count, component.size, component.size, s"$name, sparse indices", place),
      sparse.count, width = 1, component, normalized = false, stride = component.size, place)
    val values = elements(sparse.values.bufferView, sparse.values.byteOffset, sparse.count, size, size, s"$name, sparse values", place)
    for (i <- FastRange(sparse.count)) {
      val element = indices(i, 0).toLong
      if (element >= json.count) place.refuse(s"$name replaces element $element of ${json.count}")
      MemorySegment.copy(values, i.toLong * size, result, element * size, size)
    }
    result
  }
}

object GltfAccessors {
  private val widths = Map("SCALAR" -> 1, "VEC2" -> 2, "VEC3" -> 3, "VEC4" -> 4)
}
