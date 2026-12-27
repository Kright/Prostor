package me.kright.prostor.bench

import me.kright.prostor.vulkan.VulkanFormat
import org.scalatest.funsuite.AnyFunSuiteLike

import java.nio.file.Files
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq

class PictureDifferenceSuite extends AnyFunSuiteLike {
  private val formats = ArraySeq(VulkanFormat.Rgba8, VulkanFormat.Rgb10A2, VulkanFormat.Rgba16Float, VulkanFormat.B10G11R11Float)

  test("any single bit of a pixel makes another hash and is counted at its place, alpha too") {
    for (format <- formats; bit <- 0 until 8 * format.byteSize(1, 1).toInt) {
      val before = TestPictures.picture(format)
      val after = new BenchPicture(before.light, TestPictures.withBit(before.shown, pixel = 4321, bit))
      val difference = new PictureDifference(before, after)
      assert(after.hash != before.hash)
      assert(difference.light.nn.isNone)
      assert(difference.shown.nn.count == 1 && difference.shown.nn.worst == 4321, s"$format, the bit $bit")
      assert(difference.text.contains("at 121, 21, all in 121..121, 21..21"))
    }
  }

  test("a difference of light that is not seen is told as such") {
    val before = TestPictures.picture()
    val difference = new PictureDifference(before, new BenchPicture(TestPictures.withBit(before.light, pixel = 7, bit = 0), before.shown))
    assert(difference.text.startsWith("nothing of it is seen"))
    assert(difference.light.nn.count == 1)
  }

  test("pictures of two shapes are compared by their shapes") {
    val before = TestPictures.picture()
    val difference = new PictureDifference(before, new BenchPicture(before.light, TestPictures.image(VulkanFormat.Rgb10A2)))
    assert(difference.shown == null && difference.text.contains("Rgb10A2, before 200 x 100 of Rgba8"))
  }

  test("a sheet shows one pixel among a million") {
    val before = new BenchPicture(TestPictures.image(VulkanFormat.Rgba16Float, 1280, 800), TestPictures.image(VulkanFormat.Rgba8, 1280, 800))
    val after = new BenchPicture(before.light, TestPictures.withBit(before.shown, pixel = 640 * 1280 + 1000, bit = 0))
    val file = Files.createTempFile("sheet", ".png")
    try {
      new PictureSheet("one pixel", new PictureDifference(before, after)).write(file)
      val sheet = ImageIO.read(file.toFile)
      val columnWidth = (1500 - 12) / 3
      val (x, y) = (2 * (columnWidth + 6) + 1000 * columnWidth / 1280, 44 + 640 * columnWidth / 1280)
      val lit = for (dx <- -1 to 1; dy <- -1 to 1 if (sheet.getRGB(x + dx, y + dy) & 0xff) > 200 || (sheet.getRGB(x + dx, y + dy) >> 16 & 0xff) > 200) yield (dx, dy)
      assert(lit.nonEmpty)
    } finally Files.delete(file)
  }
}
