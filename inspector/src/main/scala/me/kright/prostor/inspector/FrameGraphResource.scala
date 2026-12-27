package me.kright.prostor.inspector

import me.kright.prostor.vulkan.{VulkanImage, VulkanImageUse, VulkanResource}

import scala.collection.mutable.ArrayBuffer

/** An image or a buffer by its label: one made anew after a resize takes the place of the last.
 *
 * @param label with a number when a frame uses several of one label */
final class FrameGraphResource private[inspector](val label: String, first: VulkanResource) {
  private var current: VulkanResource = first
  /** by [[FrameGraph]], of the frame it was met in last */
  private[inspector] var frameNumber = 0L
  private[inspector] var seenNs = 0L
  /** who has written each mip of each layer last in this frame; null for nobody */
  private var writers = new Array[FrameGraphState | Null](1)

  /** as a frame finds it */
  val before: FrameGraphState = new FrameGraphState(this, writer = null)
  private val states = ArrayBuffer[FrameGraphState]()

  /** the last of the label; it may be closed already */
  def resource: VulkanResource = current

  /** null for a buffer */
  def image: VulkanImage | Null = current match {
    case image: VulkanImage => image
    case _ => null
  }

  /** of its memory; 0 for what belongs to a window or to somebody else */
  def bytes: Long = current.allocatedBytes

  /** Passes draw or compute it, so it is of interest as a picture; others are filled once, as textures are. */
  def isDrawn: Boolean = {
    val image = this.image
    image != null && (image.info.target || image.info.storage || image.rest != VulkanImageUse.Sampled)
  }

  private[inspector] def beginFrame(number: Long, ns: Long, now: VulkanResource): Unit = {
    current = now
    frameNumber = number
    seenNs = ns
    val image = this.image
    val parts = if (image == null) 1 else image.info.mipLevels * image.arrayLayers
    if (writers.length != parts) writers = new Array[FrameGraphState | Null](parts)
    java.util.Arrays.fill(writers.asInstanceOf[Array[AnyRef]], null)
  }

  /** @param part mip after mip, in each layer after layer; 0 for a buffer */
  private[inspector] def lastWriter(part: Int): FrameGraphState | Null = writers(part)

  private[inspector] def written(part: Int, state: FrameGraphState): Unit = writers(part) = state

  private[inspector] def stateOf(writer: FrameGraphPass): FrameGraphState = {
    var i = 0
    while (i < states.length) {
      if (states(i).writer eq writer) return states(i)
      i += 1
    }
    val state = new FrameGraphState(this, writer)
    states += state
    state
  }

  private[inspector] def forget(writer: FrameGraphPass): Unit = states.filterInPlace(_.writer ne writer)
}
