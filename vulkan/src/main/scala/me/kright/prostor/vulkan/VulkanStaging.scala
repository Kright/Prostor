package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_TRANSFER_SRC_BIT

import scala.collection.mutable.ArrayBuffer

/** A ring of mapped memory that uploads are written into; a write that has no room there gets a buffer of its own. Under the lock of
 * [[VulkanUploads]]. */
private[vulkan] final class VulkanStaging(device: VulkanDevice, bytes: Long) extends AutoCloseable {
  require(bytes > 0 && bytes % VulkanStaging.align == 0, s"the staging of $bytes bytes is no multiple of ${VulkanStaging.align}")

  private val ring = new VulkanRawBuffer("uploads/staging", bytes, VK_BUFFER_USAGE_TRANSFER_SRC_BIT, VulkanMemory.CpuWrite)(using device)
  /** places taken, in the order of the ring */
  private val taken = new java.util.ArrayDeque[VulkanUploadWrite]()
  private val unused = ArrayBuffer[VulkanUploadWrite]()
  /** both are counted without end, the place in the ring is the rest of the division */
  private var start = 0L
  private var end = 0L

  /** whether a write of `count` bytes goes into the ring */
  def hasRoom(count: Long): Boolean = {
    freeDone()
    firstOf(count) + count - start <= bytes
  }

  def take(count: Long): VulkanUploadWrite = {
    val isInRing = hasRoom(count)
    val write = if (unused.isEmpty) new VulkanUploadWrite else unused.remove(unused.length - 1)
    if (isInRing) {
      val first = firstOf(count)
      end = first + (count + VulkanStaging.align - 1) / VulkanStaging.align * VulkanStaging.align
      write.from = ring
      write.fromByte = first % bytes
      write.ringEnd = end
      taken.addLast(write)
    } else {
      write.from = new VulkanRawBuffer("uploads/staging of a large write", count, VK_BUFFER_USAGE_TRANSFER_SRC_BIT, VulkanMemory.CpuWrite)(using device)
      write.fromByte = 0L
      write.ringEnd = -1L
    }
    write.byteCount = count
    write.isFilling = true
    write
  }

  /** the write was committed, or given up: then `after` is done already */
  def give(write: VulkanUploadWrite, after: VulkanTicket): Unit = {
    write.toBuffer = null
    write.toImage = null
    write.isFilling = false
    write.freeAfter = after
    if (write.ringEnd < 0) {
      device.lifetimes.closeLater(write.from.nn)
      write.from = null
      unused += write
    }
  }

  override def close(): Unit = ring.close()

  /** behind what is taken, and not over the end of the ring */
  private def firstOf(count: Long): Long = {
    val place = end % bytes
    if (place + count <= bytes) end else end - place + bytes
  }

  private def freeDone(): Unit = {
    var first = taken.peekFirst()
    while (first != null && !first.isFilling && device.queue.timeline.isDone(first.freeAfter)) {
      start = first.ringEnd
      unused += taken.removeFirst()
      first = taken.peekFirst()
    }
    if (taken.isEmpty) {
      start = 0L
      end = 0L
    }
  }
}


private[vulkan] object VulkanStaging {
  /** a copy into an image begins at a multiple of its texel or of its block, 16 bytes at most */
  private inline val align = 16
}
