package me.kright.prostor.editor

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** What was let go over the window, by [[me.kright.prostor.engine.FrameInput.dropped]]: the models, and why the others are not taken. */
private[editor] final class DroppedFiles(paths: ArraySeq[String], kinds: ModelKinds) {
  private val (known, others) = paths.map(Path.of(_).toAbsolutePath.normalize).distinct.partition(file => kinds.has(file) && Files.isRegularFile(file))

  def models: ArraySeq[Path] = known

  /** the one that was let go alone: it is opened, and put into nothing; null for anything else */
  val scene: Path | Null = if (known.isEmpty && others.size == 1 && FileNames.isScene(others(0)) && Files.isRegularFile(others(0))) others(0) else null

  /** for people; empty if all are taken */
  val refusal: String =
    if (others.isEmpty) ""
    else if (others.size == 1) whyNot(others(0))
    else s"${others.size} files are not taken, ${whyNot(others(0))}"

  private def whyNot(file: Path): String = {
    val name = FileNames.nameOf(file)
    if (Files.isDirectory(file)) s"$name is a folder: drop the files in it, or start with --models $file for Shift+A"
    else if (kinds.has(file) || FileNames.isScene(file) && !Files.exists(file)) s"there is no file $file"
    else if (FileNames.endsWith(file, ".blend")) s"$name: export glTF from Blender and drop that"
    else if (FileNames.isScene(file)) s"$name is a scene: drop it alone, and it is opened"
    else s"$name is no model: ${kinds.text} may be dropped"
  }
}
