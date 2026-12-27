package me.kright.prostor.scenefile

import java.io.{EOFException, IOException}
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption.{CREATE_NEW, WRITE}
import java.nio.file.{Files, LinkOption, Path, StandardCopyOption}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A scene with all files that it needs, to be copied into a folder that can be given away. What lies in the folder of the scene has the same way there, all else is in `models`.
 *
 * @param ways  to the files of models from the new folder, by the names of the models
 * @param files each once */
final class CollectedLayout private(layout: Layout, ways: Map[String, String], val files: ArraySeq[CollectedFile]) {
  import MadeFiles.naming

  /** of all files but that of the scene */
  val bytes: Long = files.iterator.map(_.bytes).sum

  /** The ways, that of the scene too, at which there is a file already: [[write]] goes over it.
   *
   * @param scene the file of the scene in the other folder
   * @throws IOException if one of them is a file that this scene is made of, or a folder */
  def taken(scene: Path): ArraySeq[String] = {
    val own = files.iterator.map(_.from.toRealPath().toString).toSet
    waysWith(scene).filter { way =>
      val there = CollectedLayout.folderOf(scene).resolve(way)
      if (Files.isDirectory(there)) throw new IOException(s"$there is a folder, and a file of the scene would be there: choose another folder")
      if (Files.exists(there) && own.contains(there.toRealPath().toString)) throw new IOException(s"$there is one of the files that the scene is made of: choose another folder")
      Files.exists(there, LinkOption.NOFOLLOW_LINKS)
    }
  }

  /** Copies all, on the thread of the caller, the file of the scene last; folders are made. By an error, an interrupt or what `tell` throws nothing of it is left, and what was there is as it was;
   * but if a move fails at the end, a folder there that cannot be written, the files of an older copy that were gone over before it are lost.
   *
   * @param scene its file in the other folder
   * @param tell  hears how many bytes are copied, at the latest after each 4 MB
   * @throws IOException with the name of the file, and as [[taken]] */
  def write(scene: Path, tell: Long => Unit = _ => ()): Unit = {
    val _ = taken(scene)
    val folder = CollectedLayout.folderOf(scene)
    val name = scene.getFileName.toString
    val aside = folder.resolve(s".$name.${ProcessHandle.current.pid}.part")
    val (there, parts) = (new MadeFiles, new MadeFiles)
    var isWhole = false
    try {
      naming(folder, "made")(there.makeFolder(folder))
      naming(aside, "made")(parts.makeFolder(aside))
      var done = 0L
      for (file <- files) {
        val part = aside.resolve(file.way)
        naming(part, "made")(parts.makeFolder(part.getParent.nn))
        parts.add(part)
        CollectedLayout.copy(file.from, part) { count =>
          done += count
          tell(done)
        }
      }
      parts.add(aside.resolve(name))
      naming(scene, "written")(layout.withFiles(folder)(model => ways(model.name)).write(aside.resolve(name)))

      for (way <- waysWith(scene)) {
        val to = folder.resolve(way)
        naming(to, "written") {
          there.makeFolder(to.getParent.nn)
          if (!Files.exists(to, LinkOption.NOFOLLOW_LINKS)) there.add(to)
          Files.move(aside.resolve(way), to, StandardCopyOption.REPLACE_EXISTING)
        }
      }
      isWhole = true
    } finally {
      parts.takeAway()
      if (!isWhole) there.takeAway()
    }
  }

  /** the scene is the last */
  private def waysWith(scene: Path): ArraySeq[String] = files.map(_.way) :+ scene.getFileName.toString
}


object CollectedLayout {
  import MadeFiles.naming

  private inline val piece = 4L << 20

  /** Finds the files and copies nothing yet.
   *
   * @param filesOf all that a file of a model is made of, itself too, whole and normal, beside it or below: `GltfReader.filesOf` of `prostor-gltf`. What it throws comes through
   * @throws IOException with the name of a file that is not there, and of the model that needs it */
  def of(layout: Layout)(filesOf: Path => ArraySeq[Path]): CollectedLayout = {
    val models = ArraySeq.from(layout.models.valuesIterator).map(model => (name = model.name, file = Layout.whole(layout.fileOf(model))))
    val byFile = models.distinctBy(_.file.toString)
    val ways = new CollectedWays(Layout.whole(layout.folder), byFile.map(_.file))
    val files = byFile.flatMap { model =>
      requireFile(model.file, model.name)
      filesOf(model.file).map { file =>
        requireFile(file, model.name)
        new CollectedFile(file, ways.wayOf(file, model.file), Files.size(file))
      }
    }
    new CollectedLayout(layout, models.map(model => (model.name, ways.wayOf(model.file, model.file))).toMap, files.distinctBy(_.way))
  }

  private def requireFile(file: Path, model: String): Unit = if (!Files.isRegularFile(file)) throw new IOException(s"there is no file $file, which the model '$model' needs")

  private def folderOf(scene: Path): Path = Layout.whole(scene).getParent.nn

  /** @param tell hears how many bytes more there are, after each piece */
  private def copy(from: Path, to: Path)(tell: Long => Unit): Unit = Using.resource(naming(from, "read")(FileChannel.open(from))) { in =>
    Using.resource(naming(to, "made")(FileChannel.open(to, CREATE_NEW, WRITE))) { out =>
      val size = in.size
      var at = 0L
      while (at < size) {
        val count = naming(from, "copied")(in.transferTo(at, Math.min(size - at, piece), out))
        if (count == 0) throw new EOFException(s"$from became shorter while it was copied")
        at += count
        tell(count)
      }
    }
  }
}
