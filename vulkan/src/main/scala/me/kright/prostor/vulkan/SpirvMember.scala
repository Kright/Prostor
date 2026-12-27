package me.kright.prostor.vulkan

/** @param offset in bytes
 *  @param isReadOnly of a block declared `readonly` */
private[vulkan] final case class SpirvMember(name: String, kind: SpirvType, offset: Int, isRowMajor: Boolean, isReadOnly: Boolean) derives CanEqual
