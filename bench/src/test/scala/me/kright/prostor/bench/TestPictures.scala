package me.kright.prostor.bench

import me.kright.prostor.vulkan.VulkanFormat

import scala.util.Random

object TestPictures {
  def image(format: VulkanFormat, width: Int = 200, height: Int = 100, seed: Int = 1): BenchImage = {
    val random = new Random(seed)
    val texel = format.byteSize(1, 1).toInt
    val bytes = random.nextBytes(width * height * texel)
    // halves of any bits may be infinite: these are from 0 to 2
    if (texel == 8) for (i <- 1 until bytes.length by 2) bytes(i) = (bytes(i) & 0x3f).toByte
    new BenchImage(width, height, format, bytes)
  }

  def withBit(image: BenchImage, pixel: Int, bit: Int): BenchImage = {
    val texel = image.format.byteSize(1, 1).toInt
    val bytes = image.bytes.clone()
    bytes(pixel * texel + bit / 8) = (bytes(pixel * texel + bit / 8) ^ 1 << bit % 8).toByte
    new BenchImage(image.width, image.height, image.format, bytes)
  }

  def picture(shown: VulkanFormat = VulkanFormat.Rgba8, seed: Int = 1): BenchPicture =
    new BenchPicture(light = image(VulkanFormat.Rgba16Float, seed = seed), shown = image(shown, seed = seed))
}
