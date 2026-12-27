package me.kright.prostor.editor

import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.loading.ModelReaders
import me.kright.prostor.model.{ModelException, ModelFiles}

import java.io.IOException
import java.lang.foreign.Arena
import java.nio.file.{Files, NoSuchFileException, Path}
import java.util.concurrent.ConcurrentLinkedQueue
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** Which files are models: those that the app has a reader for, of glTF and of the program that has opened the editor. All that is asked of a format is here. */
private[editor] final class ModelKinds(readers: ModelReaders) {
  /** for people: ".boxes, .glb and .gltf" */
  val text: String = s"${readers.endings.init.mkString(", ")} and ${readers.endings.last}"

  /** by the name alone; what ends as a scene is a scene, whoever reads it */
  def has(file: Path): Boolean = readers.readerOf(file) != null && !FileNames.isScene(file)

  /** for people; of a `.gltf` it tells nothing: the most of it is in other files */
  def sizeOf(model: Path): String =
    try if (FileNames.endsWith(model, ".gltf")) "" else FileNames.sizeText(Files.size(model)) catch { case _: IOException => "" }

  /** All files that a model is made of, itself first. Of glTF the JSON tells them, whether they are there or not; any other reader reads the whole of the model for it, which may take seconds. Any thread.
   *
   * @throws ModelException if it cannot be read */
  def filesOf(model: Path): ArraySeq[Path] = if (readers.readerOf(model) eq ModelReaders.gltf) GltfReader.filesOf(model) else filesRead(model)

  private def filesRead(model: Path): ArraySeq[Path] = {
    // a reader may have threads of its own
    val asked = new ConcurrentLinkedQueue[Path]
    asked.add(model)
    try Using.resource(Arena.ofShared())(arena => readers.source(model).read(new ModelFiles(needs = asked.add(_)))(using arena)) catch {
      case e: ModelException => throw e
      case e: NoSuchFileException => throw new ModelException(model.toString, place = "", s"there is no file ${e.getFile}, which it needs", e)
      case e: Exception => throw new ModelException(model.toString, place = "", e.toString, e)
    }
    // it may have asked for one that it can do without
    ArraySeq.from(asked.asScala).map(_.toAbsolutePath.normalize.nn).distinctBy(_.toString).filter(Files.exists(_))
  }
}
