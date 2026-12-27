package me.kright.prostor.importer.cache

import me.kright.prostor.importer.files.Ktx2Reader
import me.kright.prostor.importer.PackedModel

import java.io.IOException
import java.lang.foreign.MemorySegment
import java.nio.charset.StandardCharsets.US_ASCII
import java.nio.file.{Files, Path}
import scala.util.Using
import scala.util.matching.Regex

/** What a cache keeps in one of its two folders. A file is its own by the name and by what stands inside: a name alone may be a coincidence in the
 * folder of somebody else.
 *
 * @param goesEarlierMs so much older than it is it counts, see [[CacheFiles]] */
private[importer] enum CacheKind(val folder: String, name: Regex, val goesEarlierMs: Long) derives CanEqual {
  case Model extends CacheKind("models", """.+-[0-9a-f]{16}\.model""".r, CacheFiles.dayMs)
  case Image extends CacheKind("images", """[0-9a-f]{64}\.ktx2""".r, 0)

  private val unfinished = s"(?:${name.regex})(?:\\.stamps)?\\.[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.tmp".r

  def isNamed(fileName: String): Boolean = name.matches(fileName)

  /** of a [[WrittenBeside]] that has not come to its end */
  def isUnfinished(fileName: String): Boolean = unfinished.matches(fileName)

  /** An image without an [[ImageSeal]], of an older engine that nobody has used since, cannot be told from one of others. */
  @throws[IOException]
  def isOwn(file: Path): Boolean = {
    val beginning = Using.resource(Files.newInputStream(file))(_.readNBytes(4096))
    this match {
      case Model => CacheKind.startsWith(beginning, PackedModel.signature)
      case Image =>
        val content = file.getFileName.toString.stripSuffix(".ktx2")
        val bytes = MemorySegment.ofArray(beginning)
        try Ktx2Reader.isKtx2(bytes) && String.valueOf(Ktx2Reader.text(bytes, ImageSeal.key)).startsWith(s"$content ") catch {
          case _: IllegalArgumentException | _: IndexOutOfBoundsException => false
        }
    }
  }
}

private[importer] object CacheKind {
  def startsWith(bytes: Array[Byte], signature: String): Boolean = bytes.startsWith(signature.getBytes(US_ASCII))
}
