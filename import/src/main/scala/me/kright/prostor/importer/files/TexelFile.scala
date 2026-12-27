package me.kright.prostor.importer.files

import me.kright.prostor.importer.Pixels
import me.kright.prostor.model.{StreamMemory, TexelFormat, TexelImage}

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

/** An image that lies in its file as a device takes it: DDS or KTX2.
 *
 * @param levels slices of the file, as those of a `TexelImage` */
final class TexelFile(val width: Int, val height: Int, val format: TexelFormat, val levels: ArraySeq[MemorySegment]) {
  /** One level alone is a picture that nobody has prepared, unless it is too small for more blocks than one. */
  def hasMips: Boolean = levels.size > 1 || Math.max(width, height) <= 4

  /** the levels are copied, unless the file is of this arena already */
  def image(name: String, srgb: Boolean, content: String | Null = null)(using Arena): TexelImage =
    TexelImage(name, width, height, format, srgb, levels.map(StreamMemory.within(_)), content)

  /** each level in RGBA8, see [[BlockUnpacker]] */
  def unpacked(name: String, srgb: Boolean, content: String | Null = null)(using Arena): TexelImage =
    TexelImage(name, width, height, TexelFormat.Rgba8, srgb, levels.indices.map(level(_).memory).to(ArraySeq), content)

  def level(index: Int)(using Arena): Pixels =
    BlockUnpacker.unpack(levels(index), format, width = Math.max(width >> index, 1), height = Math.max(height >> index, 1))
}

object TexelFile {
  def isOne(file: MemorySegment): Boolean = DdsReader.isDds(file) || Ktx2Reader.isKtx2(file)

  /** What is wrong with it is an `IllegalArgumentException` with the name. */
  def open(name: String, file: MemorySegment): TexelFile =
    if (DdsReader.isDds(file)) DdsReader.open(name, file) else Ktx2Reader.open(name, file)
}
