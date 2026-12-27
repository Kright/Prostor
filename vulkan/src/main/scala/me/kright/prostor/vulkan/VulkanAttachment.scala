package me.kright.prostor.vulkan

/** What a pass draws into.
 *
 * @param view  one mip; its layers are the views of the pass
 * @param store false: nothing is left there, for what is only resolved or tested */
final case class VulkanAttachment(view: VulkanImageView, load: VulkanLoad, store: Boolean = true, resolve: VulkanResolve | Null = null)
