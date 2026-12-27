package me.kright.prostor.light.lamp

import me.kright.prostor.scene.gpu.ScratchBuffer
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

/** [[LampNumbers]] on the GPU, which stay there until others are sent. */
private[light] final class KeptNumbers(label: String)(using VulkanDevice) extends KeptMemory {
  private val buffer = new ScratchBuffer[Int](label)
  private var sent: LampNumbers | Null = null
  private var version = 0L

  def send(list: VulkanCommandList, numbers: LampNumbers): GpuAddress[Int] = {
    val isFirst = give(list)
    if ((sent eq numbers) && version == numbers.version) buffer.buffer.address
    else if (!isFirst) numbers.write(list)
    else {
      sent = numbers
      version = numbers.version
      val to = buffer.reserve(numbers.size)
      list.copyTaken(numbers.write(list).bits, to, first = 0)
      to.address
    }
  }

  override def changeAll(): Unit = sent = null

  override def close(): Unit = buffer.close()
}
