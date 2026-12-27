package me.kright.prostor.vulkan

import org.scalatest.funsuite.AnyFunSuite

class VulkanStructureBuilderSuite extends AnyFunSuite {
  test("an address is rounded up to the next multiple, over 2^63 too, and one that is a multiple stays") {
    for (base <- Seq(0L, 0x0000000105000000L, 0xffff800105000000L); alignment <- Seq(1, 64, 256); past <- 0 to 600) {
      val rounded = VulkanStructureBuilder.roundUp(base + past, alignment)
      assert(java.lang.Long.remainderUnsigned(rounded, alignment) == 0)
      assert(rounded - (base + past) >= 0 && rounded - (base + past) < alignment)
    }
  }
}
