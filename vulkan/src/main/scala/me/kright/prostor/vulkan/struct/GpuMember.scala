package me.kright.prostor.vulkan.struct

/** @param offset in bytes from the start of the structure */
final case class GpuMember(name: String, kind: GpuKind, offset: Int) derives CanEqual {
  def end: Int = offset + kind.size
}
