package me.kright.prostor.vulkan

import scala.collection.mutable.ArrayBuffer

/** What [[VulkanStructure]]s lie in: blocks of memory, for a buffer each takes the CPU longer than the building takes the GPU. An empty block is freed,
 * but for one. Any thread; those that are open when it is closed keep their blocks.
 *
 * @param blockBytes a structure larger than this has a block of its own */
final class VulkanStructureMemory(label: String, val blockBytes: Long = 4L << 20)(using VulkanDevice) extends VulkanResource(label) {
  device.requireHas(VulkanFeature.RayQuery, label)

  private val blocks = ArrayBuffer[VulkanStructureBlock]()
  private var isLeft = false
  scope.onClose(leave())
  made()

  /** of the blocks */
  override def allocatedBytes: Long = synchronized {
    var sum = 0L
    var i = 0
    while (i < blocks.length) {
      sum += blocks(i).buffer.allocatedBytes
      i += 1
    }
    sum
  }

  override def shape: String = synchronized(s"${blocks.length} blocks of structures for rays")

  /** @return the block that has now a structure of `bytes`, and where in it */
  private[vulkan] def take(bytes: Long): (block: VulkanStructureBlock, allocation: Long, offset: Long) = synchronized {
    if (isClosed) throw new IllegalStateException(s"$label is closed, and a structure is made in it")
    var i = blocks.length - 1
    while (i >= 0) {
      val place = blocks(i).take(bytes)
      if (place != null) return (blocks(i), place.allocation, place.offset)
      i -= 1
    }
    val added = new VulkanStructureBlock(device, label, Math.max(blockBytes, bytes))
    blocks += added
    val place = added.take(bytes).nn
    (added, place.allocation, place.offset)
  }

  private[vulkan] def give(block: VulkanStructureBlock, allocation: Long): Unit = synchronized {
    block.give(allocation)
    if (block.isEmpty && (isLeft || block.buffer.bytes > blockBytes || blocks.count(_.isEmpty) > 1)) drop(block)
  }

  private def leave(): Unit = synchronized {
    isLeft = true
    blocks.filter(_.isEmpty).foreach(drop)
  }

  private def drop(block: VulkanStructureBlock): Unit = {
    blocks -= block
    block.close()
  }
}
