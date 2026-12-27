package me.kright.prostor.importer

import me.kright.prostor.importer.cache.{ImageSeal, PackedImage, WrittenBeside}
import me.kright.prostor.importer.files.{Ktx2Reader, KtxTexture}
import me.kright.prostor.model.{EncodedImage, FileMemory, RawImage, TexelFormat, TexelImage}

import java.io.IOException
import java.lang.foreign.{Arena, MemorySegment}
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import scala.util.Using

/**
 * Prepared images in a folder, each in a KTX2 file named by all that its texels depend on, so nothing in it grows old. Threads and processes
 * may share it, those of an older engine too: files without an [[ImageSeal]] are theirs. It never deletes: what is not used any more is for the
 * program to remove, or the whole folder; a [[ModelCache]] does it by its bound.
 *
 * @param use called before a file is read and after one is written
 */
final class ImageCache(val folder: Path, use: Path => Unit = _ => ()) {
  /** @param content of the image */
  def file(content: String): Path =
    folder.resolve(s"$content.ktx2")

  /** null when there is none, or none that is whole */
  def find(use: ImageUse, content: String, format: TexelFormat)(using Arena): TexelImage | Null =
    readWhole(use.name, content)(image => image.format == format && image.srgb == use.srgb && image.levels.size == use.levelCount(image.width, image.height))

  /** what a prepared model asks for; what is not whole or not there is an `IllegalArgumentException`
   *
   * @param first level that is wanted: the file is read as far as that */
  def read(wanted: PackedImage, first: Int = 0)(using Arena): TexelImage = {
    val tail = if (first == 0) null else readFrom(first, wanted)
    val image = if (tail != null) tail else readWhole(wanted.name, wanted.content, first)(PackedImage(_) == wanted)
    if (image == null) throw new IllegalArgumentException(s"image '${wanted.name}' is not in the cache, or its file is spoilt: ${file(wanted.content)}")
    image
  }

  def store(image: TexelImage): Unit = {
    val content = ImageCache.contentOf(image)
    WrittenBeside(file(content))(KtxTexture.write(image, _, Map(ImageSeal.key -> ImageSeal.of(content, image))))
    use(file(content))
  }

  /** stores it if it is not there whole: files with blocks go into prepared images as they are, and by the import alone are not copied here */
  def keep(image: TexelImage): Unit = {
    val wanted = PackedImage(image)
    val isThere = Using.resource(Arena.ofConfined())(memory => readWhole(wanted.name, wanted.content)(PackedImage(_) == wanted)(using memory) != null)
    if (!isThere) store(image)
  }

  /** @param first level of what is given back, once the whole file is checked */
  private def readWhole(name: String, content: String, first: Int = 0)(isWanted: TexelImage => Boolean)(using Arena): TexelImage | Null =
    try {
      use(file(content))
      val bytes = FileMemory.read(file(content))
      val image = Ktx2Reader.read(name, bytes, content)
      val seal = Ktx2Reader.text(bytes, ImageSeal.key)
      if (!isWanted(image) || (seal != null && seal != ImageSeal.of(content, image))) null
      else {
        if (seal == null) writeSealed(image)
        if (first == 0) image else Ktx2Reader.read(name, bytes, content, first)
      }
    } catch {
      case _: IOException | _: IllegalArgumentException => null
    }

  /** @return null too if the file has no seal: whether it is whole nobody can tell by a part of it */
  private def readFrom(first: Int, wanted: PackedImage)(using Arena): TexelImage | Null =
    try {
      val path = file(wanted.content)
      use(path)
      val start = Using.resource(Arena.ofConfined())(memory => Ktx2Reader.bytesTo(first, FileMemory.read(path, Ktx2Reader.startBytes)(using memory)))
      val beginning = FileMemory.read(path, start)
      val seal = Ktx2Reader.text(beginning, ImageSeal.key)
      if (seal == null) null
      else {
        val image = Ktx2Reader.read(wanted.name, beginning, wanted.content, first)
        if (PackedImage(image) == wanted.from(first) && ImageSeal.isOf(seal, wanted.content, image, first)) image else null
      }
    } catch {
      case _: IOException | _: IllegalArgumentException => null
    }

  /** The file is of an older engine: written again with a seal, which that one does not mind. */
  private def writeSealed(image: TexelImage): Unit =
    try store(image) catch { case _: IOException | _: IllegalStateException => () }
}

object ImageCache {
  given CanEqual[ImageCache | Null, Null] = CanEqual.derived

  /** to be raised with every change of code or of a native library that changes prepared texels */
  val version = 3

  def contentOf(image: TexelImage): String = {
    val content = image.content
    if (content == null) throw new IllegalArgumentException(s"$image has no name of its content")
    content
  }

  /** the name of what the import makes of `use`: [[TexelImage.content]]
   *
   * @param format of the result */
  def contentOf(use: ImageUse, format: TexelFormat): String = use match {
    case ImageUse.Ready(image) if image.format == format && image.content != null => image.content
    case _ => hash(use, format)
  }

  private def hash(use: ImageUse, format: TexelFormat): String = {
    val digest = MessageDigest.getInstance("SHA-256")

    def addBytes(memory: MemorySegment): Unit = ByteBuffers.of(memory).foreach(digest.update(_))

    def add(part: Any): Unit = part match {
      case image: EncodedImage =>
        add(image.bytes.byteSize)
        addBytes(image.bytes)
      case image: RawImage =>
        add(s"${image.width} × ${image.height}")
        addBytes(image.texels)
      case image: TexelImage =>
        add(s"${image.width} × ${image.height} ${image.format} ${image.srgb} ${image.levels.size}")
        image.levels.foreach(addBytes)
      case nested: ImageUse =>
        add(nested.productPrefix)
        nested.productIterator.foreach(add)
      case other =>
        digest.update(s"$other;".getBytes(UTF_8))
    }

    add(version)
    add(format)
    add(use)
    HexFormat.of.formatHex(digest.digest)
  }
}
