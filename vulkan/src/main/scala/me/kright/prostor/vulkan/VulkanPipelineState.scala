package me.kright.prostor.vulkan

/** What a draw does beside its shaders. The defaults are for opaque things under a reversed depth, 1 near and 0 far.
 *
 * @param depthCompare the new depth with the one that is there; a pass without depth draws all
 * @param depthClamp   what is nearer than 1 is drawn as if it were at 1; needs [[VulkanFeature.DepthClamp]] */
final case class VulkanPipelineState(cull: VulkanCull = VulkanCull.Back,
                                     depthCompare: VulkanCompare = VulkanCompare.GreaterOrEqual,
                                     depthWrite: Boolean = true,
                                     depthBias: VulkanDepthBias = VulkanDepthBias.none,
                                     depthClamp: Boolean = false,
                                     blend: VulkanBlend = VulkanBlend.Opaque) derives CanEqual
