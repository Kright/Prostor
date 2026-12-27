package me.kright.prostor.inspector

import me.kright.prostor.vulkan.{VulkanLifetimes, VulkanResource}

import scala.collection.immutable.ArraySeq

/** What is alive on a device, asked for again when it has changed, twice a second at most: every time it is a copy of all. */
private[inspector] final class LiveResources(lifetimes: VulkanLifetimes) {
  private var seenChanges = -1L
  private var askedNs = 0L

  /** null while there is nothing new */
  def poll(): ArraySeq[VulkanResource] | Null = {
    val changes = lifetimes.changes
    val isTime = seenChanges < 0 || System.nanoTime() - askedNs > LiveResources.periodNs
    if (changes == seenChanges || !isTime) return null
    seenChanges = changes
    askedNs = System.nanoTime()
    lifetimes.live
  }

  /** the next [[poll]] gives all at once */
  def forget(): Unit = seenChanges = -1L
}


private object LiveResources {
  private inline val periodNs = 500_000_000L
}
