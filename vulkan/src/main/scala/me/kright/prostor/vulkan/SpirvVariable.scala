package me.kright.prostor.vulkan

/** @param kind of what is stored in it
 *  @param set  0 with [[binding]] for what is no descriptor
 *  @param location of an input or an output of a stage; -1 for all else, `gl_Position` too
 *  @param index    1 of the second output for [[VulkanBlend.PremultipliedByChannel]] */
private[vulkan] final case class SpirvVariable(name: String, kind: SpirvType, storageClass: Int, set: Int, binding: Int, location: Int, index: Int) derives CanEqual
