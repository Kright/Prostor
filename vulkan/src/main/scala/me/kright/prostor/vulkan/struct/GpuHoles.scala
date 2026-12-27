package me.kright.prostor.vulkan.struct

import scala.collection.mutable.ArrayBuffer

/** The bytes std430 leaves unused without a word. */
private[struct] object GpuHoles {
  /** the number of the member a hole is at, and what to do about it */
  def of(struct: GpuKind.Struct): Seq[(Int, String)] = {
    val holes = ArrayBuffer[(Int, String)]()
    var end = 0
    for ((member, i) <- struct.members.zipWithIndex) {
      val label = s"${struct.name}.${member.name}"
      if (member.offset != end) {
        holes += i -> (s"$label: ${member.kind.glsl} starts at a multiple of ${member.kind.align}, so ${bytes(member.offset - end)} before it, " +
          s"at $end, would be a hidden hole. ${remedy(member.offset - end)}")
      }
      val between = holeBetweenElements(member.kind)
      if (between != 0) holes += i -> s"$label: std430 would leave a hidden hole of ${bytes(between)} after every element of ${member.kind.glsl}"
      end = member.end
    }
    if (struct.size != end) {
      holes += struct.members.size - 1 -> (s"${struct.name}: its size is a multiple of ${struct.align}, so ${bytes(struct.size - end)} after " +
        s"the last field, ${struct.members.last.name}, at $end, would be a hidden hole. ${remedy(struct.size - end)}")
    }
    holes.toSeq
  }

  private def holeBetweenElements(kind: GpuKind): Int = kind match {
    case GpuKind.Repeated(array: GpuKind.Repeated, _) => holeBetweenElements(array)
    case GpuKind.Repeated(element, _) => GpuKind.roundUp(element.size, element.align) - element.size
    case _ => 0
  }

  private def bytes(count: Int): String = s"$count bytes"

  private def remedy(hole: Int): String = s"Put ${bytes(hole)} of other fields there or a field of Pad[$hole]"
}
