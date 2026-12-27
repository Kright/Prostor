package me.kright.prostor.vulkan

enum VulkanSwapchainState derives CanEqual {
  case Good
  /** it shows, and the window may have another size already */
  case Suboptimal
  /** nothing more is shown by it */
  case OutOfDate
  /** nor by any other of this surface */
  case SurfaceLost
}
