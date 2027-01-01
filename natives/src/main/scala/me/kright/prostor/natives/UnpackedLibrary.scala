package me.kright.prostor.natives

import java.io.InputStream
import java.net.{JarURLConnection, URL}
import java.nio.file.{FileSystemException, Files, Path, StandardCopyOption}
import java.util.zip.CRC32
import scala.util.Using

/** Libraries out of jars, in folders that programs share. */
object UnpackedLibrary {
  /** The file of `folder` with this library, written if it is not there or is another one. It is there whole or not at all, and what a program runs from is never written over: of those that start at once
   * each finds a library, though all of them unpack it.
   *
   * @param packed a file of a jar or of a folder of classes */
  def of(packed: URL, folder: Path): Path = {
    val name = packed.getPath.nn.split('/').last
    val file = folder.resolve(name)
    val sum = sumOf(packed)
    def isThere: Boolean = Files.exists(file) && Using.resource(Files.newInputStream(file))(sumOf) == sum

    if (!isThere) {
      val beside = Files.createTempFile(folder, name, ".part")
      try {
        Using.resource(packed.openStream())(Files.copy(_, beside, StandardCopyOption.REPLACE_EXISTING))
        // Windows takes no name from a library that runs: another program was first
        try Files.move(beside, file, StandardCopyOption.ATOMIC_MOVE) catch { case _: FileSystemException if isThere => () }
      } finally Files.deleteIfExists(beside)
    }
    file
  }

  /** a jar has it written down */
  private def sumOf(packed: URL): Long = packed.openConnection match {
    case jar: JarURLConnection => jar.getJarEntry.getCrc
    case _ => Using.resource(packed.openStream())(sumOf)
  }

  private def sumOf(bytes: InputStream): Long = {
    val sum = new CRC32
    val buffer = new Array[Byte](1 << 16)
    var count = bytes.read(buffer)
    while (count >= 0) {
      sum.update(buffer, 0, count)
      count = bytes.read(buffer)
    }
    sum.getValue
  }
}
