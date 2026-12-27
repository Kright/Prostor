package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.VK_ERROR_UNKNOWN

/** a call of Vulkan returned an error, or a device lacks what is asked of it
 *
 * @param result of the call, `VK_ERROR_UNKNOWN` where there was none */
final class VulkanException(message: String, cause: Throwable | Null = null, val result: Int = VK_ERROR_UNKNOWN) extends RuntimeException(message, cause)
