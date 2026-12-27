package me.kright.prostor.importer

import me.kright.prostor.model.{Model, ModelFiles}

import java.lang.foreign.Arena
import java.nio.file.Path

/** Reads files of one format, which are known by how their names end.
 *
 * @param version of what `read` does, from 1 on: a cache cannot see code, so another version has the files read anew. 0 is of the readers of the engine, whose version
 *                is [[PackedModel.version]]
 * @param endings ".boxes", of any case
 * @param read    opens the file, and those beside it, by its [[ModelFiles]]; what it does not understand is a `ModelException` with the place in the file. Any thread */
final class ModelReader(val version: Int, val endings: String*)(val read: (Path, ModelFiles) => Arena ?=> Model) {
  require(endings.nonEmpty && endings.forall(ending => ending.startsWith(".") && ending.length > 1), s"endings of files begin with a dot, and these are '${endings.mkString("', '")}'")

  /** the whole of the file, as a cache knows it */
  def source(file: Path): ModelSource = ModelSource.whole(file, version)(files => read(file, files))
}


object ModelReader {
  given CanEqual[ModelReader | Null, Null] = CanEqual.derived
}
