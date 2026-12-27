package me.kright.prostor.engine

import me.kright.prostor.vulkan.*

/** Tells once that the memory of the card is full. Nothing refuses then: what finds no room lies in the memory of the computer, and frames are slow with no
 * other sign of the reason. */
final class MemoryWatch(title: String, tell: String => Unit)(using device: VulkanDevice) {
  private var isTold = false

  /** for every frame */
  def update(): Unit = if (!isTold && device.allocator.strayedBytes > 0) {
    isTold = true
    val card = device.allocator.heaps.filter(_.deviceLocal).maxBy(_.bytes)
    tell(s"$title: there is no room on the card for ${sizeText(device.allocator.strayedBytes)} of buffers and images, so it reads them over the bus, from the memory of the computer. " +
      s"It lets this program have ${sizeText(card.budgetBytes)}; most of what there is: ${MemoryWatch.largest(device.lifetimes)}. " +
      "Less is taken by coarser models and images (`LeveledModel`), `sceneLimits`, and of the settings by `light.lamps.megabytes`, `light.sun.side`, `samples`, `scale`")
  }
}


private object MemoryWatch {
  private val told = 4

  private def largest(lifetimes: VulkanLifetimes): String = {
    lifetimes.live.filter(isForCard).groupMapReduce(_.label.takeWhile(_ != '/'))(_.allocatedBytes)(_ + _).toSeq
      .sortBy((_, bytes) => -bytes).take(told)
      .map((owner, bytes) => s"`$owner` ${sizeText(bytes)}").mkString(", ")
  }

  private def isForCard(resource: VulkanResource): Boolean = resource match {
    case buffer: VulkanBuffer[?] => buffer.memory == VulkanMemory.Gpu
    case _: VulkanReadback => false
    case _ => true
  }
}
