package me.kright.prostor.vulkan.struct

import scala.collection.immutable.ArraySeq

/** What a type is to std430: the one source of offsets, of sizes and of the text in GLSL.
 *
 * @param size in bytes */
enum GpuKind(val glsl: String, val size: Int, val align: Int) derives CanEqual {
  case Float32 extends GpuKind("float", 4, 4)
  case Int32 extends GpuKind("int", 4, 4)
  case UInt32 extends GpuKind("uint", 4, 4)
  case Handle(table: GpuHandleKind) extends GpuKind("int", 4, 4)
  case Address(target: String) extends GpuKind(s"${target}At", 8, 8)
  case Output(target: String) extends GpuKind(s"${target}Out", 8, 8)
  case UntypedAddress extends GpuKind("uvec2", 8, 8)
  case FloatVector(length: Int) extends GpuKind(s"vec$length", 4 * length, GpuKind.vectorAlign(length))
  case IntVector(length: Int) extends GpuKind(s"ivec$length", 4 * length, GpuKind.vectorAlign(length))
  case Matrix4 extends GpuKind("mat4", 64, 16)
  case Affine extends GpuKind("mat3x4", 48, 16)
  case Padding(bytes: Int) extends GpuKind(if (bytes == 4) "uint" else s"uint[${bytes / 4}]", bytes, 4)
  case Repeated(element: GpuKind, length: Int)
    extends GpuKind(GpuKind.arrayOf(element.glsl, length), GpuKind.roundUp(element.size, element.align) * length, element.align)
  /** @param scalaType the full name, to tell apart two structures of one name */
  case Struct(name: String, scalaType: String, members: ArraySeq[GpuMember])
    extends GpuKind(name, GpuKind.roundUp(members.last.end, members.map(_.kind.align).max), members.map(_.kind.align).max)
}


object GpuKind {
  def struct(name: String, scalaType: String, fields: Seq[(String, GpuKind)]): Struct = {
    var end = 0
    val members = fields.map { (fieldName, kind) =>
      val member = GpuMember(fieldName, kind, offset = roundUp(end, kind.align))
      end = member.end
      member
    }
    new Struct(name, scalaType, ArraySeq.from(members))
  }

  def roundUp(bytes: Int, align: Int): Int = (bytes + align - 1) / align * align

  /** the new dimension is the outer one, the first in GLSL */
  private[vulkan] def arrayOf(element: String, length: Int): String = {
    val (base, dimensions) = element.span(_ != '[')
    s"$base[$length]$dimensions"
  }

  private def vectorAlign(length: Int): Int = if (length == 2) 8 else 16
}
