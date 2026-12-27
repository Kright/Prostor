package me.kright.prostor.importer.files

import me.kright.prostor.importer.MipChain
import me.kright.prostor.model.{TexelFormat, TexelImage}

import java.lang.foreign.ValueLayout.JAVA_INT_UNALIGNED
import java.lang.foreign.{Arena, MemorySegment}
import java.nio.ByteOrder.LITTLE_ENDIAN
import scala.collection.immutable.ArraySeq

/** DDS with one image in blocks, BC1 to BC3, BC5 or BC7, and its mips. Whatever else is in a file, it is refused. */
object DdsReader {
  private val int = JAVA_INT_UNALIGNED.withOrder(LITTLE_ENDIAN).nn

  private val magic = code("DDS ")
  private val headerBytes = 128L
  private val headerBytesOfDx10 = 148L

  private val formats = Map(
    code("DXT1") -> TexelFormat.Bc1, code("DXT3") -> TexelFormat.Bc2, code("DXT5") -> TexelFormat.Bc3,
    code("ATI2") -> TexelFormat.Bc5, code("BC5U") -> TexelFormat.Bc5)

  // DXGI_FORMAT, of numbers and of sRGB
  private val formatsOfDx10 = Map(
    71 -> TexelFormat.Bc1, 72 -> TexelFormat.Bc1, 74 -> TexelFormat.Bc2, 75 -> TexelFormat.Bc2, 77 -> TexelFormat.Bc3, 78 -> TexelFormat.Bc3,
    83 -> TexelFormat.Bc5, 98 -> TexelFormat.Bc7, 99 -> TexelFormat.Bc7)

  def isDds(file: MemorySegment): Boolean =
    file.byteSize >= 4 && file.get(int, 0) == magic

  /** @param srgb whether they are colours: most files do not tell */
  def read(name: String, file: MemorySegment, srgb: Boolean)(using Arena): TexelImage =
    open(name, file).image(name, srgb)

  def open(name: String, file: MemorySegment): TexelFile = {
    def refuse(problem: String): Nothing = throw IllegalArgumentException(s"image '$name' is not a DDS file that is read here: $problem")

    if (file.byteSize < headerBytes || !isDds(file)) refuse("no header")
    val height = file.get(int, 12)
    val width = file.get(int, 16)
    if (width < 1 || height < 1 || width > ImageDecoder.maxSide || height > ImageDecoder.maxSide) refuse(s"it is $width × $height")
    val hasFourCode = (file.get(int, 80) & 0x4) != 0
    val fourCode = file.get(int, 84)
    if (!hasFourCode) refuse(s"${file.get(int, 88)} bits a texel in no blocks, give a PNG")
    val isDx10 = fourCode == code("DX10")
    if (isDx10 && file.byteSize < headerBytesOfDx10) refuse("no header of DX10")
    val format =
      if (isDx10) formatsOfDx10.getOrElse(file.get(int, 128), refuse(s"DXGI format ${file.get(int, 128)}"))
      else formats.getOrElse(fourCode, refuse(s"format '${textOf(fourCode)}'"))
    val otherShape = file.get(int, 112) & 0x20FE00
    if (otherShape != 0 || (isDx10 && (file.get(int, 132) != 3 || (file.get(int, 136) & 0x4) != 0 || file.get(int, 140) > 1))) {
      refuse("a cube, a volume or an array")
    }
    // some files leave it at 0
    val levelCount = Math.max(file.get(int, 28), 1)
    if (levelCount > MipChain.levelCount(width, height)) refuse(s"$levelCount levels")

    var offset = if (isDx10) headerBytesOfDx10 else headerBytes
    val levels = ArraySeq.tabulate(levelCount) { i =>
      val length = format.byteSize(Math.max(width >> i, 1), Math.max(height >> i, 1))
      if (offset + length > file.byteSize) refuse(s"level $i ends at byte ${offset + length} of ${file.byteSize}")
      val level = file.asSlice(offset, length).nn
      offset += length
      level
    }
    TexelFile(width, height, format, levels)
  }

  private def code(text: String): Int = text(0) | text(1) << 8 | text(2) << 16 | text(3) << 24

  private def textOf(code: Int): String = ArraySeq(0, 8, 16, 24).map(shift => (code >>> shift & 0xFF).toChar).mkString
}
