package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import org.lwjgl.system.MemoryUtil.{memAllocLong, memFree}
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK12.vkResetQueryPool
import org.lwjgl.vulkan.VK13.{VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, vkCmdWriteTimestamp2}
import org.lwjgl.vulkan.VkCommandBuffer

/** Two timestamps of the GPU around each row of a list, for a device with [[VulkanFeature.Timestamps]]. A stamp is taken when all
 * before it is done, so rows do not overlap: the times of the rows inside one add up to its own at most. */
private[vulkan] final class VulkanStamps(device: VulkanDevice, commands: VkCommandBuffer) extends AutoCloseable {
  import VulkanStamps.*

  private val validBits = device.queue.timestampBits
  private val periodNs = device.physical.timestampPeriodNs.toDouble

  private val scope = new CloseableScope
  /** Each for the next [[stampsPerPool]] stamps, in the order in which they are written: Mesa's driver for Intel, 25.2, takes a list for multiview
   * from such a pass to the next one, and writes zeros into the places after a stamp, one for each further view. So they must be of stamps to come. */
  private var pools = new Array[Long](0)
  private var written = 0
  /** by stamp: its row, and the complement of it when the stamp ends the row */
  private var rows = new Array[Int](0)
  /** by row, while they are read */
  private var beginnings = new Array[Long](0)
  /** of one pool: a value and whether it is there, for each query */
  private val results = memAllocLong(stampsPerPool * 2)
  scope.onClose(memFree(results))

  /** the GPU must be done with all stamps since the last reset */
  def reset(): Unit = {
    var first = 0
    while (first < written) {
      vkResetQueryPool(device.vk, pools(first / stampsPerPool), 0, stampsPerPool)
      first += stampsPerPool
    }
    written = 0
  }

  def begin(row: Int): Unit = write(row)

  def end(row: Int): Unit = write(~row)

  /** once the GPU is done with the list; a row without both its stamps is left as it is */
  def readInto(record: VulkanRecord): Unit = {
    var first = 0
    while (first < written) {
      val count = Math.min(stampsPerPool, written - first)
      results.limit(count * 2)
      val result = vkGetQueryPoolResults(device.vk, pools(first / stampsPerPool), 0, count, results, 2 * java.lang.Long.BYTES,
        VK_QUERY_RESULT_64_BIT | VK_QUERY_RESULT_WITH_AVAILABILITY_BIT)
      if (result == VK_ERROR_DEVICE_LOST) return
      if (result != VK_NOT_READY) VulkanCall.check(result, "vkGetQueryPoolResults")

      var i = 0
      while (i < count) {
        if (results.get(i * 2 + 1) != 0) {
          val row = rows(first + i)
          if (row >= 0) beginnings(row) = results.get(i * 2)
          else record.measured(~row, nsBetween(beginnings(~row), results.get(i * 2), validBits, periodNs))
        }
        i += 1
      }
      first += count
    }
  }

  override def close(): Unit = scope.close()

  private def write(row: Int): Unit = {
    if (written == rows.length) addPool()
    rows(written) = row
    vkCmdWriteTimestamp2(commands, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, pools(written / stampsPerPool), written % stampsPerPool)
    written += 1
  }

  private def addPool(): Unit = {
    val pool = scope(new VulkanQueryPool(device, VK_QUERY_TYPE_TIMESTAMP, stampsPerPool + maxViews)).handle
    vkResetQueryPool(device.vk, pool, 0, stampsPerPool)
    pools :+= pool
    rows = java.util.Arrays.copyOf(rows, pools.length * stampsPerPool)
    beginnings = new Array[Long](rows.length)
  }
}


private[vulkan] object VulkanStamps {
  inline val stampsPerPool = 128
  /** the bits of a mask of views: room after the last stamp of a pool for the zeros of that driver */
  private inline val maxViews = 32

  /** The counter of the GPU goes on from 0 after its last valid bit.
   *
   * @param periodNs of one tick */
  def nsBetween(begin: Long, end: Long, validBits: Int, periodNs: Double): Long = {
    val mask = -1L >>> (64 - validBits)
    (((end - begin) & mask) * periodNs).toLong
  }
}
