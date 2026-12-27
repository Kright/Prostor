package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure}

/** Closed by who made it, on any thread, also inside a list that uses it: its Vulkan objects are freed by [[VulkanLifetimes]].
 *
 * A subclass puts them into [[scope]], each step in `closeOnFailure`, and calls [[made]] last.
 *
 * @param label a path, `models/house/walls`: the name in messages and in RenderDoc */
abstract class VulkanResource(val label: String)(using val device: VulkanDevice) extends AutoCloseable {
  require(label.nonEmpty && !label.split("/", -1).exists(_.isEmpty), s"the label \"$label\" is not a path of names through /")
  device.lifetimes.requireOpen()

  /** for the report of a leak */
  val created: Throwable = new Throwable(s"$label was made here")

  val scope: CloseableScope = new CloseableScope

  /** given by the allocator, 0 for a resource without memory */
  def allocatedBytes: Long

  /** `1920x1080 Rgba16Float, 4 samples` */
  def shape: String

  @volatile private var closed = false

  final def isClosed: Boolean = closed

  override def close(): Unit = {
    closed = true
    device.lifetimes.retire(this)
  }

  /** for who knows that nothing uses it any more, on the GPU too */
  private[vulkan] final def closeNow(): Unit = {
    closed = true
    device.lifetimes.leave(this)
    scope.close()
  }

  protected final def made(): Unit = scope.closeOnFailure(device.lifetimes.add(this))
}
