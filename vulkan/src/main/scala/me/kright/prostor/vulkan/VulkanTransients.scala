package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.GpuStruct
import org.lwjgl.vulkan.VK10.{VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, VK_BUFFER_USAGE_TRANSFER_SRC_BIT}
import org.lwjgl.vulkan.VK12.VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT

import java.lang.foreign.MemorySegment
import scala.collection.mutable.ArrayBuffer

/** Memory the CPU writes for one list, value after value; all of it is free again when the list is done. A list that needs more than it
 * has takes a buffer twice as long, and from the next time on keeps that one alone. */
final class VulkanTransients private[vulkan](val list: VulkanCommandList) extends AutoCloseable {
  /** the last one is written into; a list that writes nothing has none */
  private val buffers = ArrayBuffer[VulkanRawBuffer]()
  /** in the last buffer */
  private var used = 0L
  private var lastOffset = 0L
  private var lastBytes = 0L

  /** what was written, in the order of [[take]] */
  private var structs = new Array[GpuStruct[?] | Null](16)
  private var addresses = new Array[Long](16)
  private var counts = new Array[Int](16)
  private var blocks = 0

  /** Room for `count` values. None have an address of their own too, that of nothing.
   *
   * @return its address; [[segment]] and [[offset]] say where to write until the next call */
  def take(struct: GpuStruct[?], count: Int): Long = {
    inlineRequire(count >= 0)(s"the list \"${list.label}\" writes $count of ${struct.kind.glsl}")
    val bytes = Math.max(count, 1).toLong * struct.kind.size
    if (buffers.isEmpty || used + bytes > last.bytes) addBuffer(bytes)
    lastOffset = used
    lastBytes = count.toLong * struct.kind.size
    used = roundUp(used + bytes)

    if (blocks == structs.length) growBlocks()
    val address = last.address + lastOffset
    structs(blocks) = struct
    addresses(blocks) = address
    counts(blocks) = count
    blocks += 1
    address
  }

  def segment: MemorySegment = last.mapped.nn

  def offset: Long = lastOffset

  /** of the last [[take]] */
  private[vulkan] def takenBytes: Long = lastBytes

  /** whether the last [[take]] has returned it */
  private[vulkan] def isLast(address: Long): Boolean = blocks > 0 && addresses(blocks - 1) == address

  /** the buffer of [[segment]] */
  private[vulkan] def buffer: VulkanRawBuffer = last

  private[vulkan] def blockCount: Int = blocks

  private[vulkan] def structOf(block: Int): GpuStruct[?] = structs(block).nn

  private[vulkan] def addressOf(block: Int): Long = addresses(block)

  private[vulkan] def countOf(block: Int): Int = counts(block)

  /** of an address in one of the buffers: whether this list has written there since it began */
  private[vulkan] def isWritten(address: Long): Boolean = blocks > 0 && !(address >= last.address + used && address < last.address + last.bytes)

  /** the block `address` lies in, -1 for none; looks at one after another */
  private[vulkan] def blockAt(address: Long): Int = {
    var i = blocks - 1
    while (i >= 0 && !(address >= addresses(i) && address < addresses(i) + counts(i).toLong * structs(i).nn.kind.size)) i -= 1
    i
  }

  /** the buffer a block is in */
  private[vulkan] def bufferOf(block: Int): VulkanRawBuffer = {
    var i = 0
    while (addresses(block) < buffers(i).address || addresses(block) >= buffers(i).address + buffers(i).bytes) i += 1
    buffers(i)
  }

  /** the GPU reads none of it any more */
  private[vulkan] def clear(): Unit = {
    while (buffers.length > 1) free(buffers.remove(0))
    used = 0L
    lastBytes = 0L
    java.util.Arrays.fill(structs.asInstanceOf[Array[AnyRef | Null]], 0, blocks, null)
    blocks = 0
  }

  override def close(): Unit = {
    buffers.foreach(free)
    buffers.clear()
  }

  private def last: VulkanRawBuffer = buffers(buffers.length - 1)

  private def addBuffer(bytes: Long): Unit = {
    val doubled = if (buffers.isEmpty) VulkanTransients.startBytes else last.bytes * 2
    val added = new VulkanRawBuffer("lists/transients", Math.max(doubled, roundUp(bytes)), VulkanTransients.usage, VulkanMemory.CpuWrite)(using list.device)
    list.device.addresses.add(added.address, added.bytes, this)
    buffers += added
    used = 0L
  }

  private def free(buffer: VulkanRawBuffer): Unit = {
    list.device.addresses.remove(buffer.address)
    buffer.close()
  }

  private def growBlocks(): Unit = {
    structs = java.util.Arrays.copyOf(structs.asInstanceOf[Array[AnyRef]], blocks * 2).asInstanceOf[Array[GpuStruct[?] | Null]]
    addresses = java.util.Arrays.copyOf(addresses, blocks * 2)
    counts = java.util.Arrays.copyOf(counts, blocks * 2)
  }

  private def roundUp(bytes: Long): Long = (bytes + VulkanTransients.align - 1) / VulkanTransients.align * VulkanTransients.align
}


private object VulkanTransients {
  /** what std430 asks of any structure */
  private inline val align = 16L
  private inline val startBytes = 64L * 1024
  private inline val usage = VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT | VK_BUFFER_USAGE_TRANSFER_SRC_BIT
}
