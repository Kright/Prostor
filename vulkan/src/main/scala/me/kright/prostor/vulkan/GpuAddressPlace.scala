package me.kright.prostor.vulkan

/** @param path     of the field, `CullPush.draws`
 *  @param isOutput written through it
 *  @param offset   in bytes from the start of the structure */
private[vulkan] final class GpuAddressPlace(val path: String, val isOutput: Boolean, val offset: Int)
