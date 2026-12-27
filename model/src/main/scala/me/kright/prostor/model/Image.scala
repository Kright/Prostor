package me.kright.prostor.model

import me.kright.gametools.mathutil.FastRange

import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

sealed trait Image {
  def name: String
}

object Image {
  given CanEqual[Image | Null, Null] = CanEqual.derived
}

/** What an import prepares. What its numbers mean, sRGB or not, is said by the map of the material that holds it. */
sealed trait SourceImage extends Image

/** @param bytes PNG, JPEG, DDS or KTX2, as in the file: of [[FileMemory.read]], for many arrays on the heap are pauses of the garbage collector */
final class EncodedImage(val name: String, val bytes: MemorySegment) extends SourceImage {
  StreamMemory.requireAnyThread(bytes, s"image '$name'")

  def this(name: String, bytes: Array[Byte]) = this(name, MemorySegment.ofArray(bytes))
}

/**
 * An image that a program has made.
 *
 * @param texels RGBA8, rows from the top, alpha not multiplied into the colours
 */
final class RawImage(val name: String, val width: Int, val height: Int, val texels: MemorySegment) extends SourceImage {
  require(width > 0 && height > 0, s"$this is $width × $height")
  require(texels.byteSize == TexelFormat.Rgba8.byteSize(width, height), s"$this: ${texels.byteSize} bytes are not $width × $height texels of RGBA8")
  StreamMemory.requireShareable(texels, toString)

  override def toString: String =
    s"image '$name'"
}

object RawImage {
  /** @param argb a texel as `BufferedImage.getRGB` gives it: 0xAARRGGBB */
  def apply(name: String, width: Int, height: Int)(argb: (x: Int, y: Int) => Int)(using Arena): RawImage = {
    val texels = StreamMemory.allocate(Math.multiplyExact(width, height), stride = 4)
    for (y <- FastRange(height); x <- FastRange(width)) {
      val texel = argb(x, y)
      val offset = (y.toLong * width + x) * 4
      texels.set(JAVA_BYTE, offset, (texel >>> 16).toByte)
      texels.set(JAVA_BYTE, offset + 1, (texel >>> 8).toByte)
      texels.set(JAVA_BYTE, offset + 2, texel.toByte)
      texels.set(JAVA_BYTE, offset + 3, (texel >>> 24).toByte)
    }
    new RawImage(name, width, height, texels)
  }
}

/** @param levels  mips from the largest one down, each half the one before, rounded down; the chain may end early
 *  @param content a name of the texels: images with the same one are alike to the last bit, wherever they come from. The import gives it; null if nobody has */
final class TexelImage(val name: String,
                       val width: Int,
                       val height: Int,
                       val format: TexelFormat,
                       val srgb: Boolean,
                       val levels: ArraySeq[MemorySegment],
                       val content: String | Null = null) extends Image {
  requireLevels()

  def levelWidth(level: Int): Int = Math.max(width >> level, 1)

  def levelHeight(level: Int): Int = Math.max(height >> level, 1)

  override def toString: String =
    s"image '$name'"

  private def requireLevels(): Unit = {
    require(width > 0 && height > 0, s"$this is $width × $height")
    val fullChain = 32 - Integer.numberOfLeadingZeros(Math.max(width, height))
    require(levels.nonEmpty && levels.size <= fullChain, s"$this, $width × $height, has ${levels.size} levels, not 1 to $fullChain")
    for (level <- levels.indices) {
      val expected = format.byteSize(levelWidth(level), levelHeight(level))
      require(levels(level).byteSize == expected, s"$this, level $level: ${levels(level).byteSize} bytes, $format needs $expected")
      StreamMemory.requireShareable(levels(level), s"$this, level $level")
    }
  }
}
