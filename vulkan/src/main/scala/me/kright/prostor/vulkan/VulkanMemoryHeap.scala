package me.kright.prostor.vulkan

/** @param usedBytes   by this process, as the driver counts it; without VK_EXT_memory_budget what VMA has taken
 * @param budgetBytes what the driver lets this process take; without VK_EXT_memory_budget 80 % of the heap
 * @param ownBytes    given to the resources of this device */
final case class VulkanMemoryHeap(deviceLocal: Boolean, bytes: Long, usedBytes: Long, budgetBytes: Long, ownBytes: Long)
