package me.kright.prostor.editor

import me.kright.prostor.scenefile.*

import java.io.IOException
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.{FileVisitOption, FileVisitResult, Files, Path, SimpleFileVisitor}
import scala.collection.immutable.ArraySeq

/** What Shift+A offers: the models of the scene, the files of models in a folder and all below it, and a place without a model.
 *
 * @param props may be none that is there; null for the folder of the scene, wherever that is saved */
private[editor] final class PropShelf(scene: EditedScene, props: Path | Null, kinds: ModelKinds, tell: String => Unit) {
  /** whole and normal */
  def folder: Path = if (props == null) scene.layout.folder else props.toAbsolutePath.normalize

  /** @param take gets the scene with the model, and the name of that, null for a place without one */
  def choices(take: (Layout, String | Null) => Unit): ArraySeq[MenuChoice] = {
    val layout = scene.layout
    val known = ArraySeq.from(layout.models.valuesIterator)
    val used = known.map(layout.fileOf)
    known.map(model => MenuChoice(model.name, "in the scene", PropShelf.heading)(take(scene.layout, model.name))) ++
      files.filterNot(used.contains).map(file => MenuChoice(folder.relativize(file).toString, kinds.sizeOf(file), PropShelf.heading)(add(file, take))) :+
      MenuChoice("a place without a model", "for the game", heading = "Empty", otherNames = "empty start trigger")(take(scene.layout, null))
  }

  private def add(file: Path, take: (Layout, String | Null) => Unit): Unit = {
    val model = FileNames.modelOf(scene.layout, file)
    if (model == null) tell(FileNames.noWayTo(file)) else take(scene.layout.withModel(model), model.name)
  }

  /** Whole and normal. Without what cannot be read, folders that begin with a dot, and what comes after a great many: the scene may lie in the home of its user. */
  def files: ArraySeq[Path] = {
    val found = ArraySeq.newBuilder[Path]
    var left = PropShelf.mostLooked
    val start = folder
    if (Files.isDirectory(start)) {
      Files.walkFileTree(start, java.util.EnumSet.noneOf(classOf[FileVisitOption]), PropShelf.deepest, new SimpleFileVisitor[Path] {
        override def preVisitDirectory(folder: Path, about: BasicFileAttributes): FileVisitResult =
          if (!folder.equals(start) && FileNames.nameOf(folder).startsWith(".")) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE

        override def visitFile(file: Path, about: BasicFileAttributes): FileVisitResult = {
          if (kinds.has(file)) found += file
          left -= 1
          if (left > 0) FileVisitResult.CONTINUE else FileVisitResult.TERMINATE
        }

        override def visitFileFailed(file: Path, why: IOException): FileVisitResult = FileVisitResult.CONTINUE

        override def postVisitDirectory(folder: Path, why: IOException): FileVisitResult = FileVisitResult.CONTINUE
      })
    }
    found.result().sorted
  }
}


private object PropShelf {
  private inline val deepest = 8
  private inline val mostLooked = 50_000
  private val heading = "Models"
}
