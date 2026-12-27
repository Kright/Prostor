package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.{GpuKind, GpuStruct}

/** a type that is pushed, or written into transient memory, with the places of what is looked at in every push */
private[vulkan] final class VulkanPushType(val struct: GpuStruct[?]) {
  val handles: Array[GpuHandlePlace] = placesOf { case (path, GpuKind.Handle(table), offset) => new GpuHandlePlace(path, table, offset) }.toArray

  val addresses: Array[GpuAddressPlace] = placesOf {
    case (path, GpuKind.Address(_) | GpuKind.UntypedAddress, offset) => new GpuAddressPlace(path, isOutput = false, offset)
    case (path, GpuKind.Output(_), offset) => new GpuAddressPlace(path, isOutput = true, offset)
  }.toArray

  private def placesOf[Place](placeOf: PartialFunction[(String, GpuKind, Int), Place]): Seq[Place] = {
    def placesIn(path: String, kind: GpuKind, start: Int): Seq[Place] = kind match {
      case GpuKind.Struct(_, _, members) => members.flatMap(member => placesIn(s"$path.${member.name}", member.kind, start + member.offset))
      case GpuKind.Repeated(element, length) => (0 until length).flatMap(i => placesIn(s"$path[$i]", element, start + i * (kind.size / length)))
      case _ => placeOf.lift((path, kind, start)).toSeq
    }

    placesIn(struct.kind.glsl, struct.kind, 0)
  }
}
