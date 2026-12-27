package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.struct.GpuStruct

import java.lang.foreign.{MemorySegment, ValueLayout}

final case class TestRecord(x: Float, y: Float, id: Int) derives GpuStruct, CanEqual


object VulkanTestData {
  def withScope[T](body: CloseableScope => T): T = {
    val scope = new CloseableScope
    try body(scope) finally scope.close()
  }

  def ints(segment: MemorySegment): Seq[Int] = segment.toArray(ValueLayout.JAVA_INT).toSeq

  /** what is in the buffer now, by a list of its own */
  def read(part: VulkanBufferPart)(using device: VulkanDevice): Seq[Int] = withScope { scope =>
    val readback = scope(new VulkanReadback("test/read", part.bytes))
    device.queue.run("test/read")(_.read(part, readback))
    ints(readback.await())
  }
}
