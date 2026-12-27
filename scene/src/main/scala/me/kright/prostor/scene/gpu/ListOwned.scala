package me.kright.prostor.scene.gpu

import me.kright.prostor.scene.given
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice, VulkanListWatcher, VulkanTicket}

/** What one command list has for itself until the GPU is done with it, and then another one, out of a [[ListOwnedPool]]. */
private[prostor] trait ListOwned extends VulkanListWatcher, AutoCloseable {
  /** null once it is submitted or given up: nothing more is recorded with this */
  @volatile private var recording: VulkanCommandList | Null = null
  @volatile private var sentWith = VulkanTicket.done

  def isFree(using VulkanDevice): Boolean = recording == null && sentWith.isDone

  /** its list is given up, or the owner of the queue has waited for it: the same in each run, however fast the GPU is */
  def isAwaited(using VulkanDevice): Boolean = recording == null && sentWith.isAwaited

  def isOf(list: VulkanCommandList): Boolean = recording eq list

  private[scene] def giveTo(list: VulkanCommandList): Unit = {
    sentWith = VulkanTicket.done
    recording = list
    list.watch(this)
  }

  override def submitted(list: VulkanCommandList): Unit = {
    sentWith = list.ticket
    recording = null
  }

  override def givenUp(list: VulkanCommandList): Unit = {
    recording = null
  }
}
