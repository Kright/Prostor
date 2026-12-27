package me.kright.prostor.vulkan

import me.kright.gametools.util.withLock
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK12.*
import org.lwjgl.vulkan.VK13.{VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, vkQueueSubmit2}

import scala.util.Using

/** Holds on the GPU what is submitted in the body of [[holding]] until its end, so "in flight" is no matter of luck. Good for one use. */
final class VulkanTestGate(using VulkanDevice) extends VulkanTestResource("test/gate") {
  private val semaphore = VulkanCall.handle("vkCreateSemaphore") { (stack, made) =>
    val timeline = VkSemaphoreTypeCreateInfo.calloc(stack).sType$Default().semaphoreType(VK_SEMAPHORE_TYPE_TIMELINE)
    vkCreateSemaphore(device.vk, VkSemaphoreCreateInfo.calloc(stack).sType$Default().pNext(timeline), null, made)
  }
  scope.onClose(vkDestroySemaphore(device.vk, semaphore, null))
  made()

  def holding[T](body: => T): T = {
    hold()
    try body finally open()
  }

  private def hold(): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    val wait = VkSemaphoreSubmitInfo.calloc(1, stack).sType$Default().semaphore(semaphore).value(1).stageMask(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT)
    val submit = VkSubmitInfo2.calloc(1, stack).sType$Default().pWaitSemaphoreInfos(wait)
    device.queue.lock.withLock(VulkanCall.check(vkQueueSubmit2(device.queue.vk, submit, VK_NULL_HANDLE), "vkQueueSubmit2"))
  }

  private def open(): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    val signal = VkSemaphoreSignalInfo.calloc(stack).sType$Default().semaphore(semaphore).value(1)
    VulkanCall.check(vkSignalSemaphore(device.vk, signal), "vkSignalSemaphore")
  }
}
