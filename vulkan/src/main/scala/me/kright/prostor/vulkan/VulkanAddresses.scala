package me.kright.prostor.vulkan

/** Whose memory an address of the GPU lies in: a push is checked by it. Any thread. */
final class VulkanAddresses {
  /** sorted; the ranges do not overlap */
  private var starts = new Array[Long](64)
  private var ends = new Array[Long](64)
  private var owners = new Array[VulkanResource | VulkanTransients | Null](64)
  private var count = 0

  /** also for a `VkBuffer` of one's own; [[remove]] goes into the scope of its owner */
  def add(address: Long, bytes: Long, owner: VulkanResource | VulkanTransients): Unit = synchronized {
    if (count == starts.length) grow()
    val index = indexAfter(address)
    move(from = index, to = index + 1)
    starts(index) = address
    ends(index) = address + bytes
    owners(index) = owner
    count += 1
  }

  def remove(address: Long): Unit = synchronized {
    val index = indexAfter(address) - 1
    require(index >= 0 && starts(index) == address, s"no memory begins at the address ${address.toHexString}")
    move(from = index + 1, to = index)
    count -= 1
    owners(count) = null
  }

  /** null for an address of nothing */
  def ownerOf(address: Long): VulkanResource | VulkanTransients | Null = synchronized {
    val index = indexAfter(address) - 1
    if (index >= 0 && address < ends(index)) owners(index) else null
  }

  /** how many ranges begin at `address` or below */
  private def indexAfter(address: Long): Int = {
    val found = java.util.Arrays.binarySearch(starts, 0, count, address)
    if (found >= 0) found + 1 else -found - 1
  }

  private def move(from: Int, to: Int): Unit = {
    System.arraycopy(starts, from, starts, to, count - from)
    System.arraycopy(ends, from, ends, to, count - from)
    System.arraycopy(owners, from, owners, to, count - from)
  }

  private def grow(): Unit = {
    starts = java.util.Arrays.copyOf(starts, count * 2)
    ends = java.util.Arrays.copyOf(ends, count * 2)
    owners = java.util.Arrays.copyOf(owners.asInstanceOf[Array[AnyRef]], count * 2).asInstanceOf[Array[VulkanResource | VulkanTransients | Null]]
  }
}
