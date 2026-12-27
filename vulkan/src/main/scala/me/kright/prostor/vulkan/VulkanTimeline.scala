package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil.{memGetLong, memPutAddress, memPutInt, memPutLong}
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK12.*
import org.lwjgl.vulkan.{VkSemaphoreCreateInfo, VkSemaphoreSignalInfo, VkSemaphoreTypeCreateInfo, VkSemaphoreWaitInfo}

/** the semaphore that counts the submits of a queue; any thread but for [[advance]], [[lose]] and [[wakeAll]] */
final class VulkanTimeline(using device: VulkanDevice) extends AutoCloseable {
  val semaphore: Long = VulkanCall.handle("vkCreateSemaphore") { (stack, made) =>
    val timeline = VkSemaphoreTypeCreateInfo.calloc(stack).sType$Default().semaphoreType(VK_SEMAPHORE_TYPE_TIMELINE)
    vkCreateSemaphore(device.vk, VkSemaphoreCreateInfo.calloc(stack).sType$Default().pNext(timeline), null, made)
  }

  @volatile private var submitted = 0L
  @volatile private var completed = 0L
  /** why the queue is of no more use, null while it works */
  @volatile private var lostBy: String | Null = null

  /** the value of the last submit */
  def last: Long = submitted

  /** no submit will come any more and the GPU runs none */
  def isLost: Boolean = lostBy != null

  def isDone(ticket: VulkanTicket): Boolean = {
    ticket.value <= completed || isLost || (ticket.value <= submitted && ticket.value <= readCompleted())
  }

  /** the owner of the queue, for a submit that follows */
  private[vulkan] def advance(): Long = {
    submitted += 1
    submitted
  }

  private[vulkan] def lose(why: String = "VK_ERROR_DEVICE_LOST"): Unit = {
    if (lostBy == null) lostBy = why
  }

  /** after [[lose]] on a device that still works: with nothing running, for a value that no submit will bring */
  private[vulkan] def wakeAll(): Unit = {
    val stack = MemoryStack.stackPush()
    try {
      // a ticket is of the next submit at most
      val info = VkSemaphoreSignalInfo.calloc(stack).sType$Default().semaphore(semaphore).value(submitted + 1)
      VulkanCall.check(vkSignalSemaphore(device.vk, info), "vkSignalSemaphore")
    } finally stack.close()
  }

  private[vulkan] def requireNotLost(): Unit = {
    val why = lostBy
    if (why != null) {
      device.lifetimes.requireOpen()
      throw new VulkanException(s"the device $device is lost, $why: what was sent may not have happened, and nothing more is sent")
    }
  }

  /** also for a value nobody has submitted yet */
  private[vulkan] def await(ticket: VulkanTicket, timeoutNs: Long): Unit = {
    if (ticket.value > completed && !isLost) {
      val result = waitSemaphore(ticket.value, timeoutNs)
      if (result == VK_TIMEOUT) throw new VulkanException(timeoutText(ticket, timeoutNs))
      if (result == VK_ERROR_DEVICE_LOST) lose()
      VulkanCall.check(result, "vkWaitSemaphores")
      readCompleted()
    }
    requireNotLost()
  }

  override def close(): Unit = {
    lose("it is closed")
    vkDestroySemaphore(device.vk, semaphore, null)
  }

  /** By addresses, as [[readCompleted]]: a frame seldom waits, so HotSpot does not compile this for long, and the buffers of LWJGL were 192
   * bytes a wait. */
  private def waitSemaphore(value: Long, timeoutNs: Long): Int = {
    val stack = MemoryStack.stackPush()
    try {
      val semaphores = stack.nmalloc(8, 8)
      val values = stack.nmalloc(8, 8)
      memPutLong(semaphores, semaphore)
      memPutLong(values, value)
      val info = stack.ncalloc(VkSemaphoreWaitInfo.ALIGNOF, 1, VkSemaphoreWaitInfo.SIZEOF)
      memPutInt(info + VkSemaphoreWaitInfo.STYPE, VK_STRUCTURE_TYPE_SEMAPHORE_WAIT_INFO)
      memPutInt(info + VkSemaphoreWaitInfo.SEMAPHORECOUNT, 1)
      memPutAddress(info + VkSemaphoreWaitInfo.PSEMAPHORES, semaphores)
      memPutAddress(info + VkSemaphoreWaitInfo.PVALUES, values)
      nvkWaitSemaphores(device.vk, info, timeoutNs)
    } finally stack.close()
  }

  private def readCompleted(): Long = {
    val stack = MemoryStack.stackPush()
    try {
      val counter = stack.nmalloc(8, 8)
      val result = nvkGetSemaphoreCounterValue(device.vk, semaphore, counter)
      if (result == VK_ERROR_DEVICE_LOST) {
        lose()
        return submitted
      }
      VulkanCall.check(result, "vkGetSemaphoreCounterValue")
      completed = memGetLong(counter)
      completed
    } finally stack.close()
  }

  private def timeoutText(ticket: VulkanTicket, timeoutNs: Long): String = {
    val seconds = timeoutNs / 1e9
    if (ticket.value <= submitted) s"$device has not done the submit ${ticket.value} in $seconds s"
    else s"what is waited for was not submitted in $seconds s: ${device.queue.owner}, the owner of the queue, must call submit or flush"
  }
}
