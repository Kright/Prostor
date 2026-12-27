package me.kright.prostor.importer.files

import me.kright.prostor.importer.MipChain
import me.kright.prostor.model.{StreamMemory, TexelFormat, TexelImage}

import java.lang.foreign.ValueLayout.{JAVA_BYTE, JAVA_INT_UNALIGNED, JAVA_LONG_UNALIGNED}
import java.lang.foreign.{Arena, MemorySegment}
import java.nio.ByteOrder.LITTLE_ENDIAN
import java.nio.charset.StandardCharsets.UTF_8
import scala.collection.immutable.ArraySeq

/** One image with its mips, in a [[TexelFormat]], without supercompression, as [[KtxTexture]] writes it. Whatever else is in a file, it is refused. */
object Ktx2Reader {
  private val int = JAVA_INT_UNALIGNED.withOrder(LITTLE_ENDIAN).nn
  private val long = JAVA_LONG_UNALIGNED.withOrder(LITTLE_ENDIAN).nn

  private val identifier = MemorySegment.ofArray(Array(0xAB, 'K', 'T', 'X', ' ', '2', '0', 0xBB, '\r', '\n', 0x1A, '\n').map(_.toByte)).nn
  private val headerBytes = 80L
  private val levelRecordBytes = 24L

  def isKtx2(file: MemorySegment): Boolean =
    file.byteSize >= headerBytes && file.asSlice(0, identifier.byteSize).mismatch(identifier) == -1

  /** @param first level that is wanted: for the levels from it on a beginning of the file is enough, [[bytesTo]] */
  def read(name: String, file: MemorySegment, content: String | Null = null, first: Int = 0)(using Arena): TexelImage = {
    val opened = open(name, file, first)
    opened.image(name, srgb = Ktx2Format.find(file.get(int, 12)).exists(_.srgb), content)
  }

  /** how many bytes from the beginning of a file have the levels from `first` on, for the smallest one is the first
   *
   * @param start of the file, at least [[startBytes]] if it is as long */
  def bytesTo(first: Int, start: MemorySegment): Long = {
    require(isKtx2(start) && first >= 0 && first < start.get(int, 40), s"it has no level $first")
    val record = headerBytes + levelRecordBytes * first
    require(record + levelRecordBytes <= start.byteSize, s"it ends before its level $first")
    val offset = start.get(long, record)
    val length = start.get(long, record + 8)
    require(offset >= record + levelRecordBytes && length >= 0 && length <= Long.MaxValue - offset, s"its level $first has $length bytes at $offset")
    offset + length
  }

  /** of a file: all that tells where its levels are */
  inline val startBytes = 1024

  /** a text among the keys and values of the file; null if it has none under this key */
  def text(file: MemorySegment, key: String): String | Null = {
    val start = Integer.toUnsignedLong(file.get(int, 56))
    val end = start + Integer.toUnsignedLong(file.get(int, 60))
    require(end <= file.byteSize, s"its keys and values end at $end, the file has ${file.byteSize} bytes")
    val wanted = s"$key\u0000".getBytes(UTF_8)
    var offset = start
    while (offset + 4 <= end) {
      val length = Integer.toUnsignedLong(file.get(int, offset))
      require(offset + 4 + length <= end, s"a key and value of $length bytes at $offset, all of them end at $end")
      val pair = file.asSlice(offset + 4, length)
      if (StreamMemory.startsWith(pair, wanted)) return new String(pair.asSlice(wanted.length).toArray(JAVA_BYTE), UTF_8)
      offset += 4 + Math.ceilDiv(length, 4) * 4
    }
    null
  }

  /** @param first level that is wanted; those before it need not be in `file` */
  def open(name: String, file: MemorySegment, first: Int = 0): TexelFile = {
    def refuse(problem: String): Nothing = throw IllegalArgumentException(s"image '$name' is not a KTX2 file that is read here: $problem")

    def expect(field: String, offset: Long, expected: Int): Unit = {
      val actual = file.get(int, offset)
      if (actual != expected) refuse(s"$field is $actual, not $expected")
    }

    if (!isKtx2(file)) refuse("no header")
    val kind = Ktx2Format.find(file.get(int, 12)).getOrElse(refuse(s"format ${file.get(int, 12)}"))
    val width = file.get(int, 20)
    val height = file.get(int, 24)
    if (width < 1 || height < 1 || width > ImageDecoder.maxSide || height > ImageDecoder.maxSide) refuse(s"it is $width × $height")
    expect("depth", 28, 0)
    expect("layers", 32, 0)
    expect("faces", 36, 1)
    expect("supercompression", 44, 0)
    val levelCount = file.get(int, 40)
    val dataFrom = headerBytes + levelRecordBytes * levelCount
    if (levelCount < 1 || levelCount > MipChain.levelCount(width, height) || dataFrom > file.byteSize || first >= levelCount) refuse(s"$levelCount levels")

    val levels = ArraySeq.tabulate(levelCount - first) { k =>
      val i = first + k
      val record = headerBytes + levelRecordBytes * i
      val offset = file.get(long, record)
      val length = file.get(long, record + 8)
      val expected = kind.format.byteSize(Math.max(width >> i, 1), Math.max(height >> i, 1))
      if (length != expected) refuse(s"level $i has $length bytes, not $expected")
      if (offset < dataFrom || offset > file.byteSize - length) refuse(s"level $i lies at $offset, outside the file")
      file.asSlice(offset, length).nn
    }
    TexelFile(Math.max(width >> first, 1), Math.max(height >> first, 1), kind.format, levels)
  }
}
