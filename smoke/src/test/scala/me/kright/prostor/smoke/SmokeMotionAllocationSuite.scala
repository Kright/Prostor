package me.kright.prostor.smoke

import me.kright.prostor.vulkan.VulkanAllocationTests

class SmokeMotionAllocationSuite extends VulkanAllocationTests {
  test("a frame of two cars that drift allocates nothing once warm") {
    val motion = new SmokeMotion(4096)
    val cars = Array(new TestCalls(motion, 0), new TestCalls(motion, 8))
    requireQuiet { _ =>
      cars(0).tell()
      cars(1).tell()
      motion.advance(1.0 / 60)
    }
    assert(motion.size > 200)
  }
}
