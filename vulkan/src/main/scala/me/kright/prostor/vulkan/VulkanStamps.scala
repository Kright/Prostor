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
  /** each for the next [[rowsPerPool]] rows; made while a list is recorded, so there is no row without a place */
  private var pools = new Array[Long](0)
  /** of one pool: a value and whether it is there, for each query */
  private val results = memAllocLong(rowsPerPool * 4)
  scope.onClose(memFree(results))

  /** @param rows stamped since the last reset; the GPU must be done with them */
  def reset(rows: Int): Unit = {
    var first = 0
    while (first < rows) {
      vkResetQueryPool(device.vk, pools(first / rowsPerPool), 0, rowsPerPool * 2)
      first += rowsPerPool
    }
  }

  /** @param row the rows are begun in the order of their numbers */
  def begin(row: Int): Unit = {
    if (row == pools.length * rowsPerPool) addPool()
    write(row, 0)
  }

  def end(row: Int): Unit = write(row, 1)

  /** once the GPU is done with the list; a row without both its stamps is left as it is */
  def readInto(record: VulkanRecord): Unit = {
    var first = 0
    while (first < record.rowCount) {
      val count = Math.min(rowsPerPool, record.rowCount - first)
      results.limit(count * 4)
      val result = vkGetQueryPoolResults(device.vk, pools(first / rowsPerPool), 0, count * 2, results, 2 * java.lang.Long.BYTES,
        VK_QUERY_RESULT_64_BIT | VK_QUERY_RESULT_WITH_AVAILABILITY_BIT)
      if (result == VK_ERROR_DEVICE_LOST) return
      if (result != VK_NOT_READY) VulkanCall.check(result, "vkGetQueryPoolResults")

      var i = 0
      while (i < count) {
        if (results.get(i * 4 + 1) != 0 && results.get(i * 4 + 3) != 0) {
          record.measured(first + i, nsBetween(results.get(i * 4), results.get(i * 4 + 2), validBits, periodNs))
        }
        i += 1
      }
      first += count
    }
  }

  override def close(): Unit = scope.close()

  private def write(row: Int, stamp: Int): Unit = {
    vkCmdWriteTimestamp2(commands, VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, pools(row / rowsPerPool), row % rowsPerPool * 2 + stamp)
  }

  private def addPool(): Unit = {
    val pool = scope(new VulkanQueryPool(device, VK_QUERY_TYPE_TIMESTAMP, rowsPerPool * 2)).handle
    vkResetQueryPool(device.vk, pool, 0, rowsPerPool * 2)
    pools :+= pool
  }
}


private[vulkan] object VulkanStamps {
  inline val rowsPerPool = 64

  /** The counter of the GPU goes on from 0 after its last valid bit.
   *
   * @param periodNs of one tick */
  def nsBetween(begin: Long, end: Long, validBits: Int, periodNs: Double): Long = {
    val mask = -1L >>> (64 - validBits)
    (((end - begin) & mask) * periodNs).toLong
  }
}
