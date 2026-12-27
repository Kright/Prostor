package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.ThreadAllocations

import scala.collection.mutable.ArrayBuffer

/** What our own code allocates once warm. The build runs the suites with LWJGL calling through JNI: through FFM a call makes an object
 * until HotSpot has inlined all of it, which is not ours to say. */
trait VulkanAllocationTests extends VulkanDeviceSuite {
  private val framesInBatch = 500
  private val maxBatches = 100
  private val quietBatches = 5

  /** Repeats `frame`, which gets its number, until it allocates nothing. It is a call, for inside this loop HotSpot has no room to inline a
   * long one. */
  protected def requireQuiet(frame: Int => Unit): Unit = {
    requireBatches(frame)(ofBatches => ofBatches.size >= quietBatches && ofBatches.takeRight(quietBatches).forall(_ == 0))
  }

  /** Repeats `frame` until a batch allocates `bytes` a frame or less. */
  protected def requireAtMost(bytes: Long)(frame: Int => Unit): Unit = {
    requireBatches(frame)(ofBatches => ofBatches.nonEmpty && ofBatches.last <= bytes * framesInBatch)
  }

  /** Bytes a frame once warm: the least of 15 batches of a hundred frames, which get their number in the batch. While it is over `enough` there are
   * more of them: on a loaded machine HotSpot is late. */
  protected def leastBytes(enough: Long = Long.MaxValue)(frame: Int => Unit): Long = {
    var least = Long.MaxValue
    var batches = 0
    while (batches < 15 || batches < maxBatches && least > enough) {
      val bytes = ThreadAllocations.during {
        var i = 0
        while (i < 100) {
          frame(i)
          i += 1
        }
      }
      least = Math.min(least, bytes / 100)
      batches += 1
    }
    least
  }

  private def requireBatches(frame: Int => Unit)(isGood: ArrayBuffer[Long] => Boolean): Unit = {
    val ofBatches = ArrayBuffer[Long]()
    while (ofBatches.size < maxBatches && !isGood(ofBatches)) {
      ofBatches += ThreadAllocations.during {
        var i = 0
        while (i < framesInBatch) {
          frame(i)
          i += 1
        }
      }
    }
    info(s"bytes a frame: ${ofBatches.map(_ / framesInBatch).mkString(", ")}")
    assert(isGood(ofBatches))
  }
}
