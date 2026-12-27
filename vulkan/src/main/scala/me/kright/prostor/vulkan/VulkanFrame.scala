package me.kright.prostor.vulkan

/** What all lists and uploads submitted since the frame before have done. Of the owner of the queue, and good until the history gives the
 * object out again; [[VulkanReport]] is a copy to keep. */
final class VulkanFrame private[vulkan] {
  /** the rows of the lists one after another, in the order of their submits */
  val record: VulkanRecord = new VulkanRecord(stamps = null)

  private var ownNumber = 0L
  private var lists = 0
  private var sentWith = VulkanFrame.open
  private var beganNs = 0L
  private var sinceLastNs = VulkanRecord.unknown
  private var waitedNs = 0L
  private var ownCpuNs = 0L

  /** from 1 */
  def number: Long = ownNumber

  /** those of the uploads too */
  def listCount: Int = lists

  /** of the submit that ended it */
  def ticket: VulkanTicket = sentWith

  /** by `System.nanoTime`, when `VulkanFrames.frame` was called */
  def cpuBeginNs: Long = beganNs

  /** from the beginning of the frame before; [[VulkanRecord.unknown]] for the first */
  def periodNs: Long = sinceLastNs

  /** in `VulkanFrames.await` since the frame before */
  def awaitNs: Long = waitedNs

  /** in `VulkanFrames.frame`: its recording and its submit */
  def cpuNs: Long = ownCpuNs

  /** the sum of the rows inside no other; [[VulkanRecord.unknown]] if the time of any of them is */
  def gpuNs: Long = {
    var sum = 0L
    var row = 0
    while (row < record.rowCount) {
      if (record.parentOf(row) < 0) sum = VulkanRecord.sum(sum, record.gpuNsOf(row))
      row += 1
    }
    sum
  }

  private[vulkan] def begin(number: Long): Unit = {
    record.clear()
    ownNumber = number
    lists = 0
    sentWith = VulkanFrame.open
  }

  private[vulkan] def add(ofList: VulkanRecord): Unit = {
    record.append(ofList)
    lists += 1
  }

  private[vulkan] def end(ticket: VulkanTicket, cpuBeginNs: Long, cpuNs: Long, periodNs: Long, awaitNs: Long): Unit = {
    sentWith = ticket
    beganNs = cpuBeginNs
    ownCpuNs = cpuNs
    sinceLastNs = periodNs
    waitedNs = awaitNs
  }
}


object VulkanFrame {
  /** later than any submit */
  private val open = VulkanTicket(Long.MaxValue)
}
