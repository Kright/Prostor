package me.kright.prostor.vulkan

/** @param anisotropy 1 for none; cut at what the device can, to 1 without [[VulkanFeature.SamplerAnisotropy]]
 *  @param compare    of one of `shadowSamplers`; null for one of `samplers` */
final case class VulkanSamplerInfo(filter: VulkanFilter = VulkanFilter.Trilinear,
                                   wrapU: VulkanWrap = VulkanWrap.Repeat,
                                   wrapV: VulkanWrap = VulkanWrap.Repeat,
                                   anisotropy: Float = 1f,
                                   compare: VulkanCompare | Null = null) derives CanEqual {
  require(anisotropy >= 1f, s"an anisotropy of $anisotropy, 1 is none")
}
