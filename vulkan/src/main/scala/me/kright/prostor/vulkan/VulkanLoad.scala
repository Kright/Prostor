package me.kright.prostor.vulkan

/** what an attachment holds when a pass begins, inside its rectangle */
enum VulkanLoad derives CanEqual {
  /** what was drawn or copied there before; a list that finds nothing there is refused by the submit */
  case Keep
  /** anything: for a pass that draws over all of it */
  case Discard
  case Clear(red: Float, green: Float, blue: Float, alpha: Float)
  /** 0 is far */
  case ClearDepth(depth: Float)
}
