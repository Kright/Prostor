package me.kright.prostor.loading

import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.importer.{ModelReader, ModelSource}
import me.kright.prostor.model.ModelException

import java.nio.file.Path
import java.util.Locale
import scala.collection.immutable.ArraySeq

/** The readers of files by how their names end: those of the program, then glTF.
 *
 * @param own for an ending of glTF one of them takes its place; two of them for one ending are refused */
final class ModelReaders(own: ModelReader*) {
  own.foreach(reader => require(reader.version > 0, s"the reader of ${reader.endings.mkString(", ")} has the version ${reader.version}, and those of a program begin with 1"))
  own.flatMap(_.endings.map(ModelReaders.lower).distinct).groupBy(identity).foreach { (ending, readers) =>
    require(readers.size == 1, s"${readers.size} readers for files that end with '$ending': which of them is to read is not known")
  }
  private val byEnding: Map[String, ModelReader] = (ModelReaders.gltf +: own).flatMap(reader => reader.endings.map(ending => ModelReaders.lower(ending) -> reader)).toMap

  /** of all of them, in small letters */
  val endings: ArraySeq[String] = byEnding.keysIterator.to(ArraySeq).sorted

  /** null for a file that none of them reads; the longest ending counts */
  def readerOf(file: Path): ModelReader | Null = {
    val name = ModelReaders.lower(file.toString)
    endings.filter(name.endsWith(_)).maxByOption(_.length).map(byEnding).orNull
  }

  /** What `app.load(file)` loads, for a tool too: `cache.prepare(readers.source(file), executor, settings)`, with the [[me.kright.prostor.importer.ImportSettings]] of that app. Of a file that none of them reads it is one that says so when it is read. */
  def source(file: Path): ModelSource = {
    val reader = readerOf(file)
    if (reader != null) reader.source(file)
    else ModelSource.whole(file, version = -1) { _ =>
      throw new ModelException(file.toString, place = "", s"nobody reads files that end so, but only ${endings.mkString(", ")}: a program gives its app a `ModelReader` for others, `readers`")
    }
  }
}


object ModelReaders {
  val gltf: ModelReader = new ModelReader(version = 0, ".glb", ".gltf")((file, files) => GltfReader.read(file, files))

  private def lower(text: String): String = text.toLowerCase(Locale.ROOT)
}
