package me.kright.prostor.sky

import me.kright.prostor.vulkan.{VulkanDevice, VulkanGlslSuite}
import me.kright.prostor.vulkan.VulkanTestData.withScope

trait SkyTests { this: VulkanGlslSuite =>
  protected def skyTest(name: String)(body: VulkanDevice ?=> TestSky => Unit): Unit = deviceTest(name) {
    withScope(scope => body(scope(new TestSky(glsl))))
  }
}
