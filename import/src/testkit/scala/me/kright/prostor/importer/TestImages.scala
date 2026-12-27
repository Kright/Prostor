package me.kright.prostor.importer

import me.kright.prostor.model.{EncodedImage, RawImage, StreamMemory, TexelFormat, TexelImage}

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.lang.foreign.{Arena, MemorySegment}
import java.nio.ByteBuffer
import java.nio.file.{Files, Path}
import java.util.zip.CRC32
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq
import scala.util.Random

object TestImages {
  val folder: Path = Path.of("src/testkit/resources").nn

  def bytes(path: String): Array[Byte] = Files.readAllBytes(folder.resolve(path)).nn

  def encoded(path: String): EncodedImage = EncodedImage(path, bytes(path))

  /** random bytes with a full chain of mips */
  def blocks(width: Int, height: Int, format: TexelFormat, srgb: Boolean)(using Arena): TexelImage = {
    val random = Random(1)
    val levels = ArraySeq.tabulate(MipChain.levelCount(width, height)) { i =>
      StreamMemory.copy(MemorySegment.ofArray(random.nextBytes(format.byteSize(Math.max(width >> i, 1), Math.max(height >> i, 1)).toInt)))
    }
    TexelImage("random", width, height, format, srgb, levels)
  }

  /** a PNG whose header promises another size */
  def withSize(png: Array[Byte], width: Int, height: Int): Array[Byte] = {
    val header = ByteBuffer.wrap(png)
    header.putInt(16, width).putInt(20, height)
    val crc = CRC32()
    crc.update(png, 12, 17)
    header.putInt(29, crc.getValue.toInt)
    png
  }

  def png(name: String, pixels: Pixels): EncodedImage = {
    val image = BufferedImage(pixels.width, pixels.height, BufferedImage.TYPE_INT_ARGB)
    for (y <- 0 until pixels.height; x <- 0 until pixels.width) image.setRGB(x, y, Integer.rotateRight(Integer.reverseBytes(pixels(x, y)), 8))
    val bytes = ByteArrayOutputStream()
    ImageIO.write(image, "png", bytes)
    EncodedImage(name, bytes.toByteArray)
  }

  def raw(name: String, pixels: Pixels): RawImage = new RawImage(name, pixels.width, pixels.height, pixels.memory)

  def make(width: Int, height: Int)(texel: (x: Int, y: Int) => Int)(using Arena): Pixels = {
    val pixels = Pixels.allocate(width, height)
    for (y <- 0 until height; x <- 0 until width) pixels(x, y) = texel(x, y)
    pixels
  }

  def noise(width: Int, height: Int, seed: Int)(using Arena): Pixels = {
    val random = Random(seed)
    make(width, height)((_, _) => random.nextInt())
  }

  /** leaves with soft edges, some a few texels wide */
  def leaves(side: Int, count: Int, seed: Int)(using Arena): Pixels = {
    val random = Random(seed)
    val alpha = new Array[Double](side * side)
    for (_ <- 0 until count) {
      val centreX = random.nextDouble() * side
      val centreY = random.nextDouble() * side
      val length = 4 + random.nextDouble() * side / 12
      val thickness = length * (0.2 + 0.3 * random.nextDouble())
      val angle = random.nextDouble() * Math.PI
      val reach = Math.ceil(length).toInt + 1
      for (dy <- -reach to reach; dx <- -reach to reach) {
        val along = dx * Math.cos(angle) + dy * Math.sin(angle)
        val across = dy * Math.cos(angle) - dx * Math.sin(angle)
        val inside = (1 - Math.hypot(along / length, across / thickness)) * thickness
        val x = Math.floorMod(centreX.toInt + dx, side)
        val y = Math.floorMod(centreY.toInt + dy, side)
        alpha(y * side + x) = Math.max(alpha(y * side + x), Math.clamp(inside + 0.5, 0.0, 1.0))
      }
    }
    make(side, side)((x, y) => Pixels.pack(60 + x % 32, 120 + y % 32, 40, Math.round(alpha(y * side + x) * 255).toInt))
  }

  def texels(level: Pixels): Seq[Int] =
    ArraySeq.tabulate(level.width * level.height)(i => level(i % level.width, i / level.width))

  def channels(texel: Int): ArraySeq[Int] =
    ArraySeq(Pixels.red(texel), Pixels.green(texel), Pixels.blue(texel), Pixels.alpha(texel))

  /** peak signal to noise, over the first `channelCount` channels */
  def decibels(actual: Pixels, expected: Pixels, channelCount: Int): Double = {
    val squares = for {
      (a, e) <- texels(actual).zip(texels(expected))
      channel <- 0 until channelCount
    } yield Math.pow(channels(a)(channel) - channels(e)(channel), 2)
    10 * Math.log10(255.0 * 255.0 / (squares.sum / squares.size))
  }
}
