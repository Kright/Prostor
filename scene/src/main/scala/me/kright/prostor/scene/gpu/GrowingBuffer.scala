package me.kright.prostor.scene.gpu

import me.kright.prostor.scene.{SceneMemory, given}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuStruct

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** A buffer that is replaced by a longer one while threads write into it and lists read it.
 *
 * The old ones stay until the list that copies them is done, and [[write]] goes into every one there is: whether such a write reaches the
 * GPU before that list or after it, the newest has it. */
final class GrowingBuffer[B <: VulkanResource](val label: String, startCount: Int)(make: Int => B)(partOf: (B, Int, Int) => VulkanBufferPart)
                                              (using device: VulkanDevice) extends VulkanListWatcher, AutoCloseable {
  /** from the oldest to the newest */
  private val generations = ArrayBuffer(new BufferGeneration(0, make(startCount), from = 0, startCount))

  def count: Int = synchronized(newest.count)

  /** Room for `count` elements at least, on any thread. [[complete]] of the next list brings the old elements. */
  def reserve(count: Int): Unit = synchronized {
    if (count > newest.count) {
      requireOpen()
      val doubled = Math.min(newest.count * 2L, Int.MaxValue).toInt
      val longer = Math.max(count, doubled)
      generations += new BufferGeneration(newest.number + 1, make(longer), from = newest.count, longer)
    }
  }

  /** An upload on any thread into elements that no list writes.
   *
   * @param fill is given the bytes of these elements; called once more for each old buffer that is still there */
  def write(first: Int, count: Int)(fill: MemorySegment => Unit): VulkanTicket = {
    val bytes = synchronized {
      require(first >= 0 && count > 0 && first <= newest.count - count,
        s"$label: $count elements from $first are written and there is room for ${newest.count}")
      partOf(newest.buffer, first, count).bytes
    }

    var ticket = VulkanTicket.done
    var step = begin(from = 0, first, count)
    while (step != null) {
      val write = step.write
      try fillStart(write.segment.asSlice(write.offset, step.bytes), bytes, fill) catch {
        case e: Throwable =>
          device.uploads.giveUp(write)
          throw e
      }
      ticket = device.uploads.commit(write)
      step = begin(step.generation + 1, first, count)
    }
    ticket
  }

  /** The newest buffer, with all elements from here on in `list`: what else this list does with them goes into this one. Lists are
   * submitted in the order of these calls. If this one is given up, the next call copies again; lists recorded in between have counted on
   * its copies and must be given up too. */
  def complete(list: VulkanCommandList): B = synchronized {
    if (generations.length > 1) copyIntoNewest(list)
    newest.buffer
  }

  /** @param usedCount of its elements */
  def memory(usedCount: Int): SceneMemory = synchronized {
    SceneMemory(label, used = usedCount * partOf(newest.buffer, 0, 1).bytes, allocated = generations.map(_.buffer.allocatedBytes).sum)
  }

  override def submitted(list: VulkanCommandList): Unit = synchronized {
    for (generation <- generations if generation.copiedBy eq list) {
      generation.copiedBy = null
      generation.isCopied = true
      device.lifetimes.closeLater(() => drop(generation))
    }
  }

  override def givenUp(list: VulkanCommandList): Unit = synchronized {
    for (generation <- generations if generation.copiedBy eq list) generation.copiedBy = null
  }

  override def close(): Unit = synchronized(generations.foreach(_.buffer.close()))

  private def newest: BufferGeneration[B] = generations(generations.length - 1)

  private def copyIntoNewest(list: VulkanCommandList): Unit = {
    var copied = 0
    for (generation <- generations if !generation.isCopied && generation.copiedBy == null && (generation ne newest)) {
      // the first of them has all that was before it
      val first = if (copied == 0) 0 else generation.from
      val count = generation.count - first
      list.copy(from = partOf(generation.buffer, first, count), to = partOf(newest.buffer, first, count))
      generation.copiedBy = list
      copied += 1
    }
    if (copied > 0) list.watch(this)
  }

  private def drop(generation: BufferGeneration[B]): Unit = synchronized {
    generations -= generation
    generation.buffer.close()
  }

  /** The write into the first buffer from the generation `from` on that has these elements, or as many of them as it is long. It is
   * begun under the lock, so the buffer outlives it. */
  private def begin(from: Int, first: Int, count: Int): (generation: Int, write: VulkanUploadWrite, bytes: Long) | Null = synchronized {
    val index = generations.indexWhere(generation => generation.number >= from && first < generation.count)
    if (index < 0) null
    else {
      val generation = generations(index)
      val part = partOf(generation.buffer, first, Math.min(count, generation.count - first))
      (generation = generation.number, write = device.uploads.begin(part), bytes = part.bytes)
    }
  }

  /** `start` may be shorter than the `bytes` that `fill` writes */
  private def fillStart(start: MemorySegment, bytes: Long, fill: MemorySegment => Unit): Unit = {
    if (start.byteSize == bytes) fill(start)
    else Using.resource(Arena.ofConfined()) { arena =>
      val all = arena.allocate(bytes, 16)
      fill(all)
      start.copyFrom(all.asSlice(0, start.byteSize))
    }
  }

  private def requireOpen(): Unit = {
    if (newest.buffer.isClosed) throw new IllegalStateException(s"$label is closed and is asked to grow")
  }
}


object GrowingBuffer {
  def of[T](label: String, startCount: Int)(using GpuStruct[T], VulkanDevice): GrowingBuffer[VulkanBuffer[T]] = {
    new GrowingBuffer(label, startCount)(count => new VulkanBuffer[T](label, count))(_.slice(_, _))
  }

  def ofIndices(label: String, indexType: VulkanIndexType, startCount: Int)(using VulkanDevice): GrowingBuffer[VulkanIndexBuffer] = {
    new GrowingBuffer(label, startCount)(count => new VulkanIndexBuffer(label, indexType, count))(_.slice(_, _))
  }
}
