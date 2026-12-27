package me.kright.prostor.imgui

import me.kright.prostor.vulkan.*

object ImGuiTestPicture {
  /** 256 × 128: red grows to the right, green downwards, blue is in squares */
  def gradient(format: VulkanFormat)(using device: VulkanDevice): VulkanImage = {
    val image = new VulkanImage(VulkanImageInfo("test/gradient", format, 256, 128, viewFormats = scala.collection.immutable.ArraySeq(VulkanFormat.Rgba8)))
    val texels = new Array[Byte](256 * 128 * 4)
    for (y <- 0 until 128; x <- 0 until 256) {
      val rgba = texel(x, y)
      for (channel <- 0 until 4) texels((y * 256 + x) * 4 + channel) = rgba(channel).toByte
    }
    VulkanTestPictures.upload(image.whole, texels)
    image
  }

  /** 8 × 8 of one grey, `grey` of 255 in what it holds, in blocks of BC2 */
  def packed(format: VulkanFormat)(using VulkanDevice): VulkanImage = {
    val image = new VulkanImage(VulkanImageInfo("test/packed", format, 8, 8))
    // alpha, then 16, 32, 16 of 31, 63, 31 twice, then no steps between them
    val block = Array.fill(8)(0xff) ++ Seq(0x10, 0x84, 0x10, 0x84, 0, 0, 0, 0)
    VulkanTestPictures.upload(image.whole, Array.fill(4)(block).flatten.map(_.toByte))
    image
  }

  inline val grey = 131

  def texel(x: Int, y: Int): Seq[Int] = Seq(x, y * 2, if ((x / 16 + y / 16) % 2 == 0) 200 else 40, 255)
}
