package me.kright.prostor.vulkan

import org.scalatest.funsuite.AnyFunSuite

import java.io.ByteArrayInputStream
import java.lang.foreign.MemorySegment
import java.nio.file.{Files, Path}
import javax.imageio.ImageIO

class VulkanPngSuite extends AnyFunSuite {
  private val rgba = Array(255, 0, 0, 0, 1, 2, 3, 4, 0, 0, 255, 255, 9, 8, 7, 6, 0, 255, 0, 255, 128, 129, 130, 131).map(_.toByte)

  test("the bytes of a png hold the colours without the alpha, and those of a file are the same") {
    val bytes = VulkanPng.encode(3, 2, MemorySegment.ofArray(rgba))
    val image = ImageIO.read(new ByteArrayInputStream(bytes)).nn
    assert((image.getWidth, image.getHeight) == (3, 2))
    val colors = for (y <- 0 until 2; x <- 0 until 3) yield image.getRGB(x, y) & 0xffffff
    assert(colors == Seq(0xff0000, 0x010203, 0x0000ff, 0x090807, 0x00ff00, 0x808182))
    val file = Path.of("target", "pictures", "six.png")
    VulkanPng.save(3, 2, MemorySegment.ofArray(rgba), file)
    assert(Files.readAllBytes(file).sameElements(bytes))
    assertThrows[IllegalArgumentException](VulkanPng.encode(3, 3, MemorySegment.ofArray(rgba)))
  }
}
