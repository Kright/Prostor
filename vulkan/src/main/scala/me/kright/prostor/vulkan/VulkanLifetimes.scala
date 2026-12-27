package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** What is alive on a device, and when what is closed is freed: when no lifespan begun before the close goes on. The true last use is
 * hidden by addresses and indices, this bound is late by the lists in flight at most. Any thread. */
final class VulkanLifetimes(deviceName: String) extends AutoCloseable {
  private var clock = 0L
  private val spans = ArrayBuffer[VulkanLifespan]()
  private val alive = mutable.LinkedHashSet[VulkanResource]()
  /** in the order of the clock */
  private val waiting = new java.util.ArrayDeque[VulkanClosed]()
  private var isClosed = false
  private var changeCount = 0L

  /** in the order of their making */
  def live: ArraySeq[VulkanResource] = synchronized(alive.to(ArraySeq))

  /** grows with every resource that is made or closed: while it stays, [[live]] is what it was */
  def changes: Long = synchronized(changeCount)

  /** closed and not freed yet */
  def waitingCount: Int = synchronized(waiting.size())

  /** the label of the lifespan that holds all closed after its beginning; null when none goes on */
  def oldest: String | Null = synchronized {
    val index = oldestIndex
    if (index < 0) null else spans(index).label
  }

  /** closes `resource` when all begun by now is over, in [[collect]]; [[VulkanResource.close]] comes here too */
  def closeLater(resource: AutoCloseable): Unit = synchronized {
    requireOpen()
    addWaiting(resource)
  }

  /** by the clock; what is closed later has a larger number */
  def now: Long = synchronized(clock)

  /** @param since a moment of [[now]]: what was closed after it waits for this lifespan */
  def begin(span: VulkanLifespan, label: String, since: Long): Unit = synchronized {
    requireOpen()
    span.label = label
    span.begunAt = since
    spans += span
  }

  def end(span: VulkanLifespan): Unit = synchronized {
    // indexWhere makes two objects a call
    var index = 0
    while (index < spans.length && (spans(index) ne span)) index += 1
    if (index < spans.length) spans.remove(index)
  }

  /** frees all that is due; the owner of the queue calls it in `flush` */
  def collect(): Unit = free(Int.MaxValue)

  /** Frees a part of what is due, a small share of a large one: a world that is closed at once would hold a frame up. The owner of the queue calls it
   * in `submit` and `await`. */
  def collectSome(): Unit = free(Math.max(VulkanLifetimes.leastFreed, waitingCount / 16))

  private[vulkan] def add(resource: VulkanResource): Unit = synchronized {
    requireOpen()
    alive += resource
    changeCount += 1
  }

  /** for what belongs to the device: whoever made it frees its scope themselves */
  private[vulkan] def leave(resource: VulkanResource): Unit = synchronized {
    alive -= resource
    changeCount += 1
  }

  private[vulkan] def retire(resource: VulkanResource): Unit = synchronized {
    if (alive.remove(resource)) {
      changeCount += 1
      addWaiting(resource.scope)
    }
  }

  /** with the GPU idle; frees all and throws a [[VulkanLeakException]] if somebody has not closed theirs */
  override def close(): Unit = {
    val (left, unfinished, closing) = synchronized {
      isClosed = true
      val left = alive.to(ArraySeq)
      val unfinished = spans.map(_.label).to(ArraySeq)
      val closing = ArrayBuffer[AutoCloseable]()
      left.foreach(resource => closing += resource.scope)
      waiting.forEach(closed => closing += closed.resource)
      alive.clear()
      spans.clear()
      waiting.clear()
      (left, unfinished, closing)
    }
    CloseableScope.close(closing)
    if (left.nonEmpty || unfinished.nonEmpty) throw new VulkanLeakException(deviceName, left, unfinished)
  }

  private def free(count: Int): Unit = {
    var failure: Throwable | Null = null
    var left = count
    var due = if (left > 0) pollDue() else null
    while (due != null) {
      try due.close() catch {
        case e: Throwable => failure = joined(failure, e)
      }
      left -= 1
      due = if (left > 0) pollDue() else null
    }
    if (failure != null) throw failure
  }

  private def addWaiting(resource: AutoCloseable): Unit = {
    clock += 1
    waiting.addLast(new VulkanClosed(resource, clock))
  }

  private def pollDue(): AutoCloseable | Null = synchronized {
    val first = waiting.peekFirst()
    val index = oldestIndex
    if (first == null || (index >= 0 && spans(index).begunAt < first.closedAt)) null
    else waiting.removeFirst().resource
  }

  private def oldestIndex: Int = {
    var oldest = -1
    var i = 0
    while (i < spans.length) {
      if (oldest < 0 || spans(i).begunAt < spans(oldest).begunAt) oldest = i
      i += 1
    }
    oldest
  }

  /** a call of Vulkan on a closed device kills the JVM */
  def requireOpen(): Unit = synchronized {
    if (isClosed) throw new IllegalStateException(s"the Vulkan device $deviceName is closed")
  }
}


private object VulkanLifetimes {
  /** Images of 4 MB take 0.1 ms each on the RTX 4080, and the memory of a block that gets empty with them 1 to 4 ms. */
  private inline val leastFreed = 8
}
