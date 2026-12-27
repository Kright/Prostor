package me.kright.prostor.vulkan

import org.lwjgl.vulkan.KHRSurface.*

class VulkanHeadlessWindowSuite extends VulkanWindowTests with VulkanHeadlessWindows {
  test("a display on its side is turned to by the system, and by nobody where the system cannot") {
    val (upright, turned) = (VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR, VK_SURFACE_TRANSFORM_ROTATE_90_BIT_KHR)
    assert(VulkanSwapchain.transformOf(supported = upright | turned, current = turned) == upright)
    assert(VulkanSwapchain.transformOf(supported = upright, current = upright) == upright)
    assert(VulkanSwapchain.transformOf(supported = turned, current = turned) == turned)
  }
}
