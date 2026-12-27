package me.kright.prostor.vulkan.struct

/** @param path   with a dot between a struct and its field
 *  @param stride of an array, 0 for anything else */
final case class SpirvField(path: String, glslType: String, offset: Int, stride: Int) derives CanEqual
