package me.kright.prostor.importer

import me.kright.prostor.model.{Model, ModelFiles}

import java.lang.foreign.Arena
import java.nio.file.Path

/** A model that a [[ModelCache]] finds again, and how it is made where it is not found. Two with one file, key and version are equal, whatever they read.
 *
 * @param file absolute; null for a model that is none of a file
 * @param key  empty for the whole of a file
 * @param read opens its files by [[ModelFiles]]: by these alone the cache knows that the model is another now. Any thread */
final class ModelSource private(val file: Path | Null, val key: String, val version: Int)(val read: ModelFiles => Arena ?=> Model) {
  /** of the model, for people: its key, or the name of its file */
  def name: String = if (file == null || key.nonEmpty) key else String.valueOf(file.getFileName)

  override def equals(other: Any): Boolean = other match {
    case source: ModelSource => key == source.key && version == source.version && String.valueOf(file) == String.valueOf(source.file)
    case _ => false
  }

  override def hashCode: Int = (String.valueOf(file), key, version).hashCode

  override def toString: String = if (file == null) key else if (key.isEmpty) file.toString else s"$file, '$key'"
}


object ModelSource {
  given CanEqual[ModelSource, ModelSource] = CanEqual.derived

  given CanEqual[ModelSource | Null, Null] = CanEqual.derived

  /** A model by code of the program.
   *
   * @param key     which one: of those of its file, or of all without a file. Programs share the folder of a cache, so there it begins with the name of the program
   * @param version of what `read` does and of what it takes from elsewhere than its files: another one has the model made anew
   * @param file    that it is read from; `read` has to open it by its [[ModelFiles]] */
  def apply(key: String, version: Int, file: Path | Null = null)(read: ModelFiles => Arena ?=> Model): ModelSource = {
    require(key.nonEmpty, s"a model of ${if (file == null) "the program" else s"'$file'"} needs a key, by which a cache tells it from others")
    new ModelSource(absolute(file), key, version)(read)
  }

  /** All of a file, as a [[ModelReader]] reads it: `ModelSource.whole(file)(files => GltfReader.read(file, files))`
   *
   * @param version 0 is of a reader of the engine */
  def whole(file: Path, version: Int = 0)(read: ModelFiles => Arena ?=> Model): ModelSource = new ModelSource(absolute(file), key = "", version)(read)

  private def absolute(file: Path | Null): Path | Null = if (file == null) null else file.toAbsolutePath.normalize
}
