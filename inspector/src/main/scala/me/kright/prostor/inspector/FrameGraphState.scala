package me.kright.prostor.inspector

import me.kright.prostor.vulkan.VulkanImageView

/** An image or a buffer as one pass has left it.
 *
 * @param writer null for what was there before the frame */
final class FrameGraphState private[inspector](val resource: FrameGraphResource, val writer: FrameGraphPass | Null) {
  private[inspector] var seen: VulkanImageView | Null = null

  /** what is written of an image, or read of what no pass has written; null for a buffer */
  def view: VulkanImageView | Null = seen

  /** the same in the next frame, and when the graph is gathered anew */
  val name: String = if (writer == null) resource.label else s"${resource.label} after ${writer.path}"

  override def toString: String = name
}


object FrameGraphState {
  given CanEqual[FrameGraphState, FrameGraphState] = CanEqual.derived
}
