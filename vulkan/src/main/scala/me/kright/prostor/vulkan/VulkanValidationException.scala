package me.kright.prostor.vulkan

/** A warning or worse of the validation layer or the driver. It is made in the callback of Vulkan, which runs inside the call at
 * fault, so its stack is that of the call. */
final class VulkanValidationException(message: String) extends RuntimeException(message)
