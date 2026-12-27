package me.kright.prostor.sky

import me.kright.prostor.vulkan.{VulkanCommandList, VulkanImage}

/** the mips of an image, each of the one before */
private[sky] final class MipChain(val image: VulkanImage) {
  private val mips = Array.tabulate(image.info.mipLevels)(i => image.view(mips = i to i))

  def fill(list: VulkanCommandList): Unit = {
    var i = 1
    while (i < mips.length) {
      list.blit(mips(i - 1), mips(i))
      i += 1
    }
  }
}
