package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure, withLock}
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK13.{VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, vkQueueSubmit2}

import java.util.concurrent.locks.Lock

/** The queue for graphics and compute. Lists are recorded on any thread; [[owner]] alone submits, and frees what is done.
 *
 * @param timestampBits of its family, those that are valid
 * @param lock          held here around every use of `vk`; to be held by whoever else uses it, OpenXR for one */
final class VulkanQueue private[vulkan](device: VulkanDevice,
                                        val vk: VkQueue,
                                        val family: Int,
                                        val timestampBits: Int,
                                        val lock: Lock) extends AutoCloseable {
  private val scope = new CloseableScope

  val timeline: VulkanTimeline = scope(new VulkanTimeline(using device))

  private[vulkan] val lists = scope(new VulkanListPool(device))

  private val commandInfos = scope.addOrCloseScope(new StructArray[VkCommandBufferSubmitInfo, VkCommandBufferSubmitInfo.Buffer](VkCommandBufferSubmitInfo.calloc(_)))
  private val signals = scope.addOrCloseScope(new StructArray[VkSemaphoreSubmitInfo, VkSemaphoreSubmitInfo.Buffer](VkSemaphoreSubmitInfo.calloc(_)))
  private val submitInfo = scope.addOrCloseScope(VkSubmitInfo2.calloc(1)).sType$Default()

  /** of the submit that is made now */
  private val sending = new java.util.ArrayList[VulkanCommandList]()
  private val presents = new VulkanPresents
  /** in the order of their submits */
  private val inFlight = new java.util.ArrayDeque[VulkanCommandList]()

  /** One tool that looks at the lists begun from now on, null for none. While there is one, their records tell what each row uses
   * ([[VulkanRecord.uses]]); without it nothing is written there. Any thread. */
  @volatile var observer: VulkanListObserver | Null = null

  /** is given the record of each list that is done */
  private[vulkan] var history: VulkanFrameHistory | Null = null

  @volatile private var ownerThread = Thread.currentThread()

  /** the last submit that the owner has waited for */
  @volatile private var lastAwaited = 0L

  /** the thread that submits; at first the one that made the device */
  def owner: Thread = ownerThread

  /** called by the owner before `next` submits */
  def handOver(next: Thread): Unit = {
    requireOwner()
    ownerThread = next
  }

  /** Records and submits; the owner only. A body that throws drops its list, nothing of it reaches the GPU; so does a refused submit. */
  inline def run(label: String)(inline body: VulkanCommandList => Unit): VulkanTicket = {
    requireOwner()
    submitOwn(record(label)(body))
  }

  /** on any thread; the list is submitted once by the owner, or closed */
  inline def record(label: String)(inline body: VulkanCommandList => Unit): VulkanCommandList = {
    val list = begin(label)
    list.closeOnFailure {
      body(list)
      list.end()
    }
    list
  }

  /** [[record]] for a list whose body is not one block: it is ended by its `end` */
  def begin(label: String): VulkanCommandList = {
    val list = lists.take()
    list.begin(label, device.lifetimes.now)
    list
  }

  /** the uploads so far and the list after them */
  def submit(list: VulkanCommandList): VulkanTicket = {
    requireNotSending()
    sending.add(list)
    send()
  }

  /** the uploads so far and the lists after them, in this order */
  def submit(lists: VulkanCommandList*): VulkanTicket = {
    requireOwner()
    // a lazy sequence may record, submit or throw on the way
    val made = lists.toArray
    requireNotSending()
    made.foreach(sending.add(_))
    send()
  }

  /** the uploads alone; without any it only frees what is done, and the ticket is that of the last submit */
  def flush(): VulkanTicket = {
    requireNotSending()
    if (device.uploads.isEmpty) {
      collect()
      return VulkanTicket(timeline.last)
    }
    val ticket = send()
    device.lifetimes.collect()
    ticket
  }

  def requireOwner(): Unit = {
    val caller = Thread.currentThread()
    if (caller ne owner) throw new IllegalStateException(s"the queue of $device belongs to $owner and is called from $caller")
  }

  /** of the owner; the submit in progress would lose its lists */
  private def requireNotSending(): Unit = {
    requireOwner()
    if (!sending.isEmpty) throw new IllegalStateException(s"the queue of $device is used inside a submit, by a watcher of one of its lists")
  }

  /** for [[run]]: its caller has no list to give up when nothing was sent */
  private[vulkan] def submitOwn(list: VulkanCommandList): VulkanTicket = {
    val before = timeline.last
    try submit(list) catch {
      case e: Throwable =>
        // once it is sent it may be already used again by another thread
        if (timeline.last == before) list.closeOnFailure(throw e)
        throw e
    }
  }

  private[vulkan] def isAwaited(ticket: VulkanTicket): Boolean = ticket.value <= lastAwaited || timeline.isLost

  private[vulkan] def await(ticket: VulkanTicket, timeoutNs: Long): Unit = {
    val owned = Thread.currentThread() eq owner
    if (owned) requireNotSending()
    if (owned && ticket.value > timeline.last && !timeline.isLost) flush()
    timeline.await(ticket, timeoutNs)
    if (owned) {
      lastAwaited = Math.max(lastAwaited, ticket.value)
      endDone()
      device.lifetimes.collectSome()
    }
  }

  /** after it nothing submitted is running, on a lost device too */
  private[vulkan] def waitIdle(): Unit = {
    val result = lock.withLock(vkQueueWaitIdle(vk))
    if (result == VK_ERROR_DEVICE_LOST) timeline.lose()
    else VulkanCall.check(result, "vkQueueWaitIdle")
    collect()
  }

  override def close(): Unit = scope.close()

  private def send(): VulkanTicket = {
    try {
      timeline.requireNotLost()
      var i = 0
      while (i < sending.size) {
        val list = sending.get(i)
        list.requireRecorded()
        if (sending.indexOf(list) < i) throw new IllegalArgumentException(s"the list \"${list.label}\" is twice in one submit")
        list.requireOrder(sending, i)
        list.images.requireStored(sending, i)
        presents.add(list)
        i += 1
      }

      val uploads = device.uploads.take(next = sending)
      if (uploads != null) sending.add(0, uploads)
      val ticket = VulkanTicket(timeline.last)
      val refusal = submitToVulkan(uploads)
      i = 0
      while (i < sending.size) {
        sending.get(i).sent(ticket)
        inFlight.addLast(sending.get(i))
        i += 1
      }
      val failure = if (refusal != null) refusal else present()
      val ofWatchers = tellSubmitted()
      if (failure != null) fail(joined(failure, ofWatchers).nn)
      endDone()
      device.lifetimes.collectSome()
      if (ofWatchers != null) throw ofWatchers
      device.instance.messages.throwKept()
      ticket
    } finally {
      sending.clear()
      presents.clear()
    }
  }

  /** @return the error, null for none */
  private def submitToVulkan(uploads: VulkanCommandList | Null): Throwable | Null = {
    try {
      if (uploads != null) uploads.finish()
      commandInfos.clear()
      var i = 0
      while (i < sending.size) {
        commandInfos.next().sType$Default().commandBuffer(sending.get(i).vk)
        i += 1
      }
      signals.clear()
      signalAfterAll(timeline.semaphore, timeline.last)
      i = 0
      while (i < presents.count) {
        signalAfterAll(presents(i).drawn, value = 0)
        i += 1
      }
      submitInfo.pCommandBufferInfos(commandInfos.filled).pSignalSemaphoreInfos(signals.filled)

      val result = lock.withLock(vkQueueSubmit2(vk, submitInfo, VK_NULL_HANDLE))
      VulkanCall.check(result, "vkQueueSubmit2")
      null
    } catch {
      case e: Throwable => e
    }
  }

  /** @param value of a timeline, 0 for a binary semaphore */
  private def signalAfterAll(semaphore: Long, value: Long): Unit =
    signals.next().sType$Default().semaphore(semaphore).value(value).stageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT)

  /** @return the error, null for none */
  private def tellSubmitted(): Throwable | Null = {
    var failure: Throwable | Null = null
    var i = 0
    while (i < sending.size) {
      failure = joined(failure, sending.get(i).tellSubmitted())
      i += 1
    }
    failure
  }

  /** @return the error, null for none; a window that wants another swapchain is none */
  private def present(): Throwable | Null = {
    if (presents.count == 0) return null
    try {
      lock.withLock(presents.present(vk))
      null
    } catch {
      case e: Throwable => e
    }
  }

  /** The value of this submit will never come, or the semaphores of windows are in no known state, and tickets were given: whatever the
   * error was, the queue is of no more use. */
  private def fail(failure: Throwable): Unit = {
    val result = lock.withLock(vkQueueWaitIdle(vk))
    timeline.lose(failure match {
      case e: VulkanException => e.getMessage.nn
      case e => e.toString
    })
    try {
      if (result == VK_SUCCESS) timeline.wakeAll()
      collect()
    } catch {
      case e: Throwable => failure.addSuppressed(e)
    }
    throw failure
  }

  private def collect(): Unit = {
    endDone()
    device.lifetimes.collect()
  }

  /** lists that are done are given back, and what they measured is kept */
  private def endDone(): Unit = {
    val frames = history
    var first = inFlight.peekFirst()
    while (first != null && timeline.isDone(first.ticket)) {
      inFlight.removeFirst()
      try {
        first.record.readStamps()
        if (frames != null) frames.add(first.record, first.ticket)
      } finally first.release()
      first = inFlight.peekFirst()
    }
    // not what the timeline says now: a list may have been done since the loop has asked
    if (frames != null) frames.advance(last = VulkanTicket(if (first == null) timeline.last else first.ticket.value - 1))
  }
}
