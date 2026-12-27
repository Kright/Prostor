package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.{VK_INDEX_TYPE_UINT16, VK_INDEX_TYPE_UINT32}

import java.lang.foreign.{MemorySegment, ValueLayout}

enum VulkanIndexType(val vk: Int, val bytes: Int) derives CanEqual {
  case UInt16 extends VulkanIndexType(VK_INDEX_TYPE_UINT16, 2)
  case UInt32 extends VulkanIndexType(VK_INDEX_TYPE_UINT32, 4)

  /** @param index of 32 bits without a sign for [[UInt32]] */
  def write(index: Int, segment: MemorySegment, offset: Long): Unit = {
    if (this == UInt32) {
      segment.set(ValueLayout.JAVA_INT, offset, index)
    } else {
      if ((index & 0xffff) != index) throw new IllegalArgumentException(s"the index $index does not fit in $this")
      segment.set(ValueLayout.JAVA_SHORT, offset, index.toShort)
    }
  }
}
