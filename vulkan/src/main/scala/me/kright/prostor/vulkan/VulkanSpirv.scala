package me.kright.prostor.vulkan

import java.lang.foreign.MemorySegment

/** One stage of a program, compiled. The names of structures and fields must be left in it, for push constants are checked by them.
 *
 * @param name  what errors call it, `cull.comp`
 * @param words native memory that lives as long as this object */
final class VulkanSpirv(val stage: VulkanShaderStage, val name: String, val words: MemorySegment) {
  require(words.isNative && words.byteSize > 0 && words.byteSize % 4 == 0, s"$name: SPIR-V is native memory of 32-bit words")
}
