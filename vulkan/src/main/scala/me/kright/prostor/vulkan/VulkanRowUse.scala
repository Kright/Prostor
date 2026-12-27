package me.kright.prostor.vulkan

/** What a row of a record does with an image or a buffer.
 *
 * @param reads  needs what was there before
 * @param writes leaves something there */
enum VulkanRowUse(val reads: Boolean, val writes: Boolean) derives CanEqual {
  /** draws into an attachment that was cleared or whose content was dropped */
  case Draws extends VulkanRowUse(reads = false, writes = true)
  /** draws into what an attachment has, or into a rectangle of it */
  case Continues extends VulkanRowUse(reads = true, writes = true)
  /** makes one sample of several there */
  case Resolves extends VulkanRowUse(reads = false, writes = true)
  /** By a shader of compute, as `writes` has said. It may read what was there, and nobody tells. */
  case Writes extends VulkanRowUse(reads = false, writes = true)
  /** a buffer: declared by `reads`, or its address was pushed */
  case Reads extends VulkanRowUse(reads = true, writes = false)
  /** an image whose handle was pushed */
  case Samples extends VulkanRowUse(reads = true, writes = false)
  case CopiesFrom extends VulkanRowUse(reads = true, writes = false)
  case CopiesInto extends VulkanRowUse(reads = false, writes = true)
}
