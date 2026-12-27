package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.GpuHandleKind

/** @param path   of the field, `LampPush.shadow`
 *  @param offset in bytes from the start of the structure */
private[vulkan] final class GpuHandlePlace(val path: String, val kind: GpuHandleKind, val offset: Int)
