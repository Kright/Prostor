package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.util.Random

/** pictures of noise, up and back */
object VulkanTestPictures {
  /** the bytes of [[VulkanImageView.bytes]], good texels of any format: depth and floats are numbers from 0 to 1 */
  def noise(view: VulkanImageView, seed: Int): Array[Byte] = {
    val random = new Random(seed)
    val bytes = new Array[Byte](view.bytes.toInt)
    if (view.format == VulkanFormat.D32Float) {
      val floats = Array.fill(bytes.length / 4)(random.nextFloat())
      MemorySegment.ofArray(bytes).copyFrom(MemorySegment.ofArray(floats))
    } else random.nextBytes(bytes)
    bytes
  }

  /** part after part, in the order of a readback */
  def upload(view: VulkanImageView, texels: Array[Byte])(using device: VulkanDevice): VulkanTicket = {
    var first = 0L
    var ticket = VulkanTicket.done
    for (mip <- view.mips; layer <- view.layers) {
      ticket = device.uploads.writeImage(view.image, mip, layer) { segment =>
        segment.copyFrom(MemorySegment.ofArray(texels).asSlice(first, segment.byteSize))
        first += segment.byteSize
      }
    }
    assert(first == texels.length)
    ticket
  }

  /** what is in the view now, by a list of its own */
  def read(view: VulkanImageView)(using device: VulkanDevice): Array[Byte] = withScope { scope =>
    val readback = scope(new VulkanReadback("test/picture", view.bytes))
    device.queue.run("test/picture")(_.read(view, readback))
    bytes(readback)
  }

  def bytes(readback: VulkanReadback)(using VulkanDevice): Array[Byte] = readback.await().toArray(ValueLayout.JAVA_BYTE)

  def isSame(texels: Array[Byte], others: Array[Byte]): Boolean = java.util.Arrays.equals(texels, others)
}
