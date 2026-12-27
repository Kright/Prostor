package me.kright.prostor.inspector

import me.kright.prostor.vulkan.VulkanRowUse

/** what a pass does with an image or a buffer: the state it finds there, or the one it leaves
 *
 * @param use [[VulkanRowUse.Writes]] of a state that is found: a shader may read what it writes over, and nobody tells */
final case class FrameGraphUse(state: FrameGraphState, use: VulkanRowUse) derives CanEqual
