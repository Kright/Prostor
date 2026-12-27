package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryUtil.{memGetInt, memPutInt}
import org.lwjgl.system.Struct

/** A struct inside a struct, filled without allocation. LWJGL makes an object at every look at one, `barrier.subresourceRange()`, and its setter
 * copies through two memory segments, 80 bytes that HotSpot does not take away. */
private[vulkan] object StructPart {
  extension (part: Struct[?]) {
    /** @param offset of the part, a constant of the class of `whole`: `VkImageMemoryBarrier2.SUBRESOURCERANGE` */
    def copyInto(whole: Struct[?], offset: Int): Unit = {
      val from = part.address()
      val to = whole.address() + offset
      // all structs of Vulkan are of whole words
      var byte = 0
      while (byte < part.sizeof()) {
        memPutInt(to + byte, memGetInt(from + byte))
        byte += Integer.BYTES
      }
    }
  }
}
