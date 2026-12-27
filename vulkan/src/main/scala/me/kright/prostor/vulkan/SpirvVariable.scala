package me.kright.prostor.vulkan

/** @param kind of what is stored in it
 *  @param set  0 with [[binding]] for what is no descriptor
 *  @param location of an input or an output of a stage; -1 for all else, `gl_Position` too */
private[vulkan] final case class SpirvVariable(name: String, kind: SpirvType, storageClass: Int, set: Int, binding: Int, location: Int) derives CanEqual
