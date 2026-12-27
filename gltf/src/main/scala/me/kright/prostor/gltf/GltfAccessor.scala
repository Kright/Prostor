package me.kright.prostor.gltf

import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.{JAVA_BYTE, JAVA_FLOAT_UNALIGNED, JAVA_INT_UNALIGNED, JAVA_SHORT_UNALIGNED}
import java.nio.ByteOrder

/** `count` elements of `width` numbers each, whatever their type in the file. A number that is not finite is refused when read. */
final class GltfAccessor(val name: String,
                         val memory: MemorySegment,
                         val count: Int,
                         val width: Int,
                         val component: ComponentType,
                         val normalized: Boolean,
                         val stride: Long,
                         val place: GltfPlace) {
  private val isScaled = normalized && component.steps != 1
  private val divisor = if (isScaled) component.steps else 1.0

  def apply(element: Int, number: Int): Double = {
    val value = raw(element * stride + number * component.size) / divisor
    if (!value.isFinite) place.refuse(s"$name, element $element is $value")
    if (isScaled) Math.max(value, -1.0) else value
  }

  private def raw(offset: Long): Double =
    component match {
      case ComponentType.Byte => memory.get(JAVA_BYTE, offset)
      case ComponentType.UnsignedByte => java.lang.Byte.toUnsignedInt(memory.get(JAVA_BYTE, offset))
      case ComponentType.Short => memory.get(GltfAccessor.littleShort, offset)
      case ComponentType.UnsignedShort => java.lang.Short.toUnsignedInt(memory.get(GltfAccessor.littleShort, offset))
      case ComponentType.UnsignedInt => Integer.toUnsignedLong(memory.get(GltfAccessor.littleInt, offset)).toDouble
      case ComponentType.Float => memory.get(GltfAccessor.littleFloat, offset)
    }
}

object GltfAccessor {
  given CanEqual[GltfAccessor | Null, Null] = CanEqual.derived

  private val littleShort = JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN)
  private val littleInt = JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN)
  private val littleFloat = JAVA_FLOAT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN)
}
