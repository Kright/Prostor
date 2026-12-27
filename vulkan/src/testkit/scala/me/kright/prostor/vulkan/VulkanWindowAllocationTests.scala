package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.VulkanTestPictures.{noise, upload}

abstract class VulkanWindowAllocationTests extends VulkanAllocationTests with VulkanTestWindows {
  deviceTest("a frame shown in two windows allocates nothing") {
    withScope { scope =>
      val frames = scope(new VulkanFrames(kept = 8))
      val picture = scope(new VulkanImage(VulkanImageInfo("test/picture", VulkanFormat.Rgba8, 32, 16)))
      upload(picture.whole, noise(picture.whole, seed = 1))
      val main = scope(new VulkanWindowSurface("main", scope(open(32, 16))))
      val other = scope(new VulkanWindowSurface("other", scope(open(48, 48))))
      requireQuiet(_ => frame(frames, picture.whole, main, other))
      assert(main.swapchain != null && other.swapchain != null)
    }
  }

  private def frame(frames: VulkanFrames, picture: VulkanImageView, main: VulkanWindowSurface, other: VulkanWindowSurface)
                   (using VulkanDevice): Unit = {
    frames.await()
    main.asked = VulkanSignal.Hdr10
    main.tellLight(peak = 1000, black = 0)
    main.acquire(vsync = false)
    other.acquire(vsync = false, timeoutNs = 0L)
    poll()
    frames.frame { list =>
      list.show(picture, main)
      list.show(picture, other)
    }
  }
}
