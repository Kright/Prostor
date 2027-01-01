package me.kright.prostor.osm.source

import java.io.{BufferedInputStream, BufferedOutputStream, DataInputStream, DataOutputStream}
import java.nio.file.{FileSystemException, Files, Path, StandardCopyOption}
import scala.collection.immutable.ArraySeq
import scala.jdk.StreamConverters.*
import scala.util.Using

private[osm] object WholeFile {
  /** as [[write]], a folder; one that is there already stays as it is */
  def writeFolder(folder: Path)(fill: Path => Unit): Unit = {
    Files.createDirectories(folder.getParent)
    val beside = Files.createTempDirectory(folder.getParent, folder.getFileName.toString).nn
    try {
      fill(beside)
      try Files.move(beside, folder, StandardCopyOption.ATOMIC_MOVE) catch {
        case _: FileSystemException if Files.exists(folder) =>
      }
    } finally deleteFolder(beside)
  }

  def deleteFolder(folder: Path): Unit =
    if (Files.exists(folder)) Using.resource(Files.walk(folder).nn)(_.toScala(ArraySeq)).reverseIterator.foreach(Files.delete)

  /** Whole or not at all, also when two write it at once or a program ends amid it; with its folder, if there is none.
   *
   * @param fill writes the file that it is given, which then takes the place of `file` */
  def write(file: Path)(fill: Path => Unit): Unit = {
    Files.createDirectories(file.getParent)
    val beside = Files.createTempFile(file.getParent, file.getFileName.toString, ".part").nn
    try {
      fill(beside)
      Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } finally Files.deleteIfExists(beside)
  }

  /** as [[write]], numbers */
  def writeData(file: Path)(fill: DataOutputStream => Unit): Unit =
    write(file)(beside => Using.resource(new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(beside))))(fill))

  def readData[T](file: Path)(take: DataInputStream => T): T =
    Using.resource(new DataInputStream(new BufferedInputStream(Files.newInputStream(file))))(take)
}
