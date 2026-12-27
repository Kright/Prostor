package me.kright.prostor.vulkan

enum VulkanRowKind derives CanEqual {
  /** a part of a list named by the caller */
  case Scope
  /** a copy for the CPU */
  case Read
  /** between buffers or images, a blit and `clearDraws` too */
  case Copy
  /** a bracket of dispatches */
  case Compute
  /** a bracket of structures for rays */
  case Build
  /** a pass of draws */
  case Render
  /** the uploads of a submit; without time of the CPU, other threads have written them */
  case Uploads
}
