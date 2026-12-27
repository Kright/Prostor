package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope

import java.lang.foreign.ValueLayout

/** What a stale index meets in a slot of the table that was freed. Made with the first slot that can be freed, for a new image waits for
 * the next uploads; no resource of the program, so no report of leaks names it. */
private[vulkan] final class VulkanStandIns(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope

  /** a `VkImageView` for a slot of the array */
  def of(array: VulkanTableArray): Long = array match {
    case VulkanTableArray.Textures => checker.handle
    case VulkanTableArray.Arrays => layeredChecker
    case VulkanTableArray.Storages => sink.handle
    case VulkanTableArray.Samplers => throw new IllegalArgumentException("a sampler lives as long as the device")
  }

  override def close(): Unit = scope.close()

  /** magenta and black */
  private lazy val checker: VulkanImageView = {
    val image = own(new VulkanImage(VulkanImageInfo("table/checker", VulkanFormat.Rgba8, VulkanStandIns.side, VulkanStandIns.side)))
    device.uploads.writeImage(image) { texels =>
      for (i <- 0 until VulkanStandIns.side * VulkanStandIns.side) {
        val isMagenta = (i + i / VulkanStandIns.side) % 2 == 0
        texels.setAtIndex(ValueLayout.JAVA_INT, i, if (isMagenta) 0xffff00ff else 0xff000000)
      }
    }
    image.whole
  }

  private lazy val layeredChecker = checker.handleAs(isArray = true)

  /** one texel to be written into and read by nobody */
  private lazy val sink: VulkanImageView = {
    own(new VulkanImage(VulkanImageInfo("table/sink", VulkanFormat.Rgba8, 1, 1, storage = true), rest = VulkanImageUse.Storage)).whole
  }

  private def own(image: VulkanImage): VulkanImage = {
    device.lifetimes.leave(image)
    scope(image.scope)
    image
  }
}


private object VulkanStandIns {
  private inline val side = 8
}
