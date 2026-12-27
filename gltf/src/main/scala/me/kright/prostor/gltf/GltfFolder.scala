package me.kright.prostor.gltf

import me.kright.prostor.model.{FileMemory, ModelFiles}

import java.io.IOException
import java.lang.foreign.{Arena, MemorySegment}
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.util.Base64

/** Reads what the URIs of a file name: data in the URI itself and files in the folder of the file or below it. */
final class GltfFolder(folder: Path, files: ModelFiles = new ModelFiles())(using arena: Arena) {
  private val root = folder.toAbsolutePath.normalize

  def fetch(uri: String, place: GltfPlace): MemorySegment =
    if (GltfFolder.isData(uri)) decodeData(uri, place) else read(resolve(uri, place), place)

  def read(file: Path, place: GltfPlace): MemorySegment = {
    files.needs(file)
    GltfFolder.reading(file, place) {
      val bytes = place.checked(FileMemory.read(file))
      files.opened(file, bytes)
      bytes
    }
  }

  /** Backslashes count as slashes, as the specification advises and Windows does. Links of the file system are followed. */
  def resolve(uri: String, place: GltfPlace): Path = {
    val relative = place.checked(URLDecoder.decode(uri.replace("+", "%2B"), StandardCharsets.UTF_8)).replace('\\', '/')
    if (GltfFolder.scheme.findPrefixOf(relative).isDefined) place.refuse(s"the URI '$relative' has a scheme, only data: and files are read")
    if (relative.startsWith("/")) place.refuse(s"the URI '$relative' is absolute")
    val file = place.checked(root.resolve(relative)).normalize
    if (!file.startsWith(root)) place.refuse(s"the URI '$relative' leaves the folder of the file")
    file
  }

  private def decodeData(uri: String, place: GltfPlace): MemorySegment = {
    val comma = uri.indexOf(',')
    if (comma < 0 || !uri.substring(0, comma).endsWith(";base64")) place.refuse("a data URI that is not base64")
    val bytes = place.checked(Base64.getDecoder.decode(uri.substring(comma + 1)))
    place.checked(arena.allocate(bytes.length)).copyFrom(MemorySegment.ofArray(bytes))
  }
}

object GltfFolder {
  private val scheme = "[A-Za-z][A-Za-z0-9+.-]*:".r

  /** the bytes are in the URI itself */
  def isData(uri: String): Boolean = uri.regionMatches(true, 0, "data:", 0, 5)

  /** what the disk refuses is refused with this place */
  def reading[T](file: Path, place: GltfPlace)(read: => T): T = {
    if (!Files.isRegularFile(file)) place.refuse(s"there is no file '$file'")
    try read catch case e: IOException => place.refuse(s"'$file' cannot be read: $e", e)
  }
}
