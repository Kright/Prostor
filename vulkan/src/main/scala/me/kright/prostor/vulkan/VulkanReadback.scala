package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_TRANSFER_DST_BIT

import java.lang.foreign.MemorySegment

/** Memory a list copies into for the CPU. The bytes are good until the next list that reads into it is submitted. */
final class VulkanReadback(label: String, val bytes: Long)(using VulkanDevice) extends VulkanResource(label), VulkanListWatcher {
  val raw: VulkanRawBuffer = scope(new VulkanRawBuffer(label, bytes, VK_BUFFER_USAGE_TRANSFER_DST_BIT, VulkanMemory.CpuRead))
  made()

  /** one for all calls, for to make it is an object */
  private val readOnly = raw.mapped.nn.asReadOnly()
  /** the list that will copy into it, not submitted yet */
  @volatile private var orderedBy: VulkanCommandList | Null = null
  /** the last submit that copies into it, [[VulkanTicket.done]] before the first */
  @volatile private var copiedWith = VulkanTicket.done

  /** never waits; null until the last copy ordered is done */
  def ready: MemorySegment | Null = {
    if (orderedBy == null && isEverCopied && copiedWith.isDone) segment else null
  }

  def await(timeoutNs: Long = device.physical.patienceNs): MemorySegment = {
    val list = orderedBy
    if (list != null) throw new IllegalStateException(s"$label is awaited and the list \"${list.label}\" that reads into it is not submitted")
    if (!isEverCopied) throw new IllegalStateException(s"$label is awaited and no list has read into it")
    copiedWith.await(timeoutNs)
    segment
  }

  /** throws when the memory is freed, by [[VulkanRawBuffer.mapped]] */
  private def segment: MemorySegment = {
    val _ = raw.mapped
    readOnly
  }

  override def allocatedBytes: Long = raw.allocatedBytes

  override def shape: String = s"a readback of $bytes bytes"

  private[vulkan] def order(list: VulkanCommandList): Unit = synchronized {
    val before = orderedBy
    if (before != null) throw new IllegalStateException(s"$label is read into by the list \"${before.label}\", which is not submitted yet")
    orderedBy = list
  }

  override protected[vulkan] def submitted(list: VulkanCommandList): Unit = {
    copiedWith = list.ticket
    orderedBy = null
  }

  override protected[vulkan] def givenUp(list: VulkanCommandList): Unit = {
    orderedBy = null
  }

  private def isEverCopied: Boolean = copiedWith != VulkanTicket.done
}
