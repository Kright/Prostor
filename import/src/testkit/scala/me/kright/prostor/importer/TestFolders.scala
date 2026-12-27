package me.kright.prostor.importer

import java.nio.file.{Files, Path}
import scala.jdk.StreamConverters.*
import scala.util.Using

object TestFolders {
  /** folders and links too */
  def all(folder: Path): Vector[Path] = Using.resource(Files.walk(folder))(_.toScala(Vector)).sortBy(_.toString)

  def files(folder: Path): Vector[Path] = if (Files.exists(folder)) all(folder).filter(Files.isRegularFile(_)) else Vector.empty

  def delete(folder: Path): Unit = Using.resource(Files.walk(folder))(_.toScala(Vector)).reverse.foreach(Files.delete(_))
}
