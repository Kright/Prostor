package me.kright.prostor.vulkan

/** in a part of an image, by the last that has written there */
private[vulkan] enum VulkanLeft derives CanEqual {
  case Stored
  /** the pass has dropped what it drew */
  case Nothing
}
