package me.kright.prostor.vulkan

import scala.collection.mutable

/** The last frames the GPU is done with. A list goes to its frame by its ticket when the queue takes it back, so this needs neither
 * timestamps nor a window. The owner of the queue only.
 *
 * @param capacity frames kept */
final class VulkanFrameHistory private[vulkan](val capacity: Int) {
  inlineRequire(capacity >= 1)(s"a history of $capacity frames")

  /** those that are done, then those in flight, then the one that is not ended */
  private val frames = mutable.ArrayDeque[VulkanFrame]()
  private val spare = mutable.ArrayDeque[VulkanFrame]()
  private val nodes = new VulkanNodes
  private var done = 0
  begin(number = 1)

  /** of the frames that are done, [[capacity]] at most */
  def length: Int = done

  /** @param index 0 for the oldest */
  def apply(index: Int): VulkanFrame = {
    inlineRequire(index >= 0 && index < done)(s"the frame $index of $done")
    frames(index)
  }

  /** the last frame the GPU is done with; null before the first */
  def completed: VulkanFrame | Null = if (done == 0) null else frames(done - 1)

  /** the number of the frame that is not ended: what is submitted now is of it */
  def openNumber: Long = frames.last.number

  /** The times by the path of labels, summed over all frames kept at the moment of the call: divided by [[length]] they are those of a
   * mean frame. The next call fills the same object. */
  def timings: VulkanNodes = {
    nodes.reset()
    var i = 0
    while (i < done) {
      nodes.add(frames(i).record)
      i += 1
    }
    nodes
  }

  /** @param ticket of the list; tickets come in the order of the submits */
  private[vulkan] def add(record: VulkanRecord, ticket: VulkanTicket): Unit = {
    var i = done
    while (frames(i).ticket.value < ticket.value) i += 1
    frames(i).add(record)
  }

  /** what is submitted later than `ticket` is of the next frame */
  private[vulkan] def end(ticket: VulkanTicket, cpuBeginNs: Long, awaitNs: Long): Unit = {
    val ended = frames.last
    val periodNs = if (frames.length == 1) VulkanRecord.unknown else cpuBeginNs - frames(frames.length - 2).cpuBeginNs
    ended.end(ticket, cpuBeginNs, cpuNs = System.nanoTime() - cpuBeginNs, periodNs, awaitNs)
    begin(ended.number + 1)
  }

  /** @param last the lists of this submit and of all before it are added */
  private[vulkan] def advance(last: VulkanTicket): Unit = {
    while (frames(done).ticket.value <= last.value) {
      if (done == capacity) spare += frames.removeHead()
      else done += 1
    }
  }

  /** of the submit that ended the frame `count` before the one that is not ended: 1 for the last [[VulkanFrames.frame]], which the GPU may still draw */
  def ticketBefore(count: Int): VulkanTicket = {
    val index = frames.length - 1 - count
    if (index < 0) VulkanTicket.done else frames(index).ticket
  }

  private def begin(number: Long): Unit = {
    val frame = if (spare.isEmpty) new VulkanFrame else spare.removeHead()
    frame.begin(number)
    frames += frame
  }
}
