package me.kright.prostor.inspector

import me.kright.prostor.vulkan.{VulkanCommandList, VulkanListObserver, VulkanQueue}

/** [[FrameGraph.recorder]] for several that wait for a frame at a time: the last one that leaves takes it from the queue. */
private[inspector] final class SharedRecorder extends VulkanListObserver {
  private var users = 0

  override def rowRecorded(list: VulkanCommandList, row: Int): Unit = ()

  def leave(queue: VulkanQueue): Unit = {
    users -= 1
    if (users == 0 && (queue.observer eq this)) queue.observer = null
  }
}


private[inspector] object SharedRecorder {
  /** null where another observer is at the queue, which stays */
  def join(queue: VulkanQueue): SharedRecorder | Null = {
    if (queue.observer == null) queue.observer = new SharedRecorder
    queue.observer match {
      case shared: SharedRecorder =>
        shared.users += 1
        shared
      case _ => null
    }
  }
}
