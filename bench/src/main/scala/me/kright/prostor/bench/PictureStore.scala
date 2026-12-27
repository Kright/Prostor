package me.kright.prostor.bench

import java.nio.channels.FileChannel
import java.nio.file.attribute.FileTime
import java.nio.file.{Files, NoSuchFileException, Path, StandardCopyOption, StandardOpenOption}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** Pictures of trees of sources on one device with one driver: each different picture once, by its hash, and what each tree has drawn as a text for
 * a scene. Several programs may use it at once: the time of the folder of a tree is that of its last use, by any of them. */
final class PictureStore(root: Path, device: String) {
  private val folder = root.resolve(device.replaceAll("[^A-Za-z0-9.]+", "-"))
  private val pictures: Path = Files.createDirectories(folder.resolve("pictures"))

  /** null for a tree that was never asked for its scenes */
  def scenesOf(tree: String): ArraySeq[String] | Null = {
    touch(ofTree(tree))
    val file = ofTree(tree).resolve(PictureStore.scenes)
    if (Files.exists(file)) ArraySeq.from(Files.readAllLines(file).asScala) else null
  }

  def keepScenes(tree: String, scenes: Seq[String]): Unit = {
    Files.createDirectories(ofTree(tree))
    replace(ofTree(tree).resolve(PictureStore.scenes))(Files.write(_, scenes.asJava))
  }

  /** null if it is not drawn yet, or its picture is lost */
  def of(tree: String, scene: String): SceneShot | Null = {
    touch(ofTree(tree))
    val file = ofTree(tree).resolve(s"$scene.txt")
    val shot = if (Files.exists(file)) SceneShot.parse(Files.readString(file)) else null
    if (shot != null && Files.exists(pictureFile(shot.picture))) shot else null
  }

  def keep(tree: String, scene: String, picture: BenchPicture, facts: FrameFacts): Unit = {
    val file = pictureFile(picture.hash)
    if (!touch(file)) replace(file)(picture.write(_))
    Files.createDirectories(ofTree(tree))
    replace(ofTree(tree).resolve(s"$scene.txt"))(Files.writeString(_, SceneShot(picture.hash, facts).text))
  }

  def picture(hash: String): BenchPicture = BenchPicture.read(pictureFile(hash))

  /** Forgets the trees that were used longest ago, and the pictures that only they have, until so many bytes are left; those of the last hour stay, however large:
   * a program may be comparing with them. */
  def shrinkTo(bytes: Long): Unit = Using.resource(FileChannel.open(folder.resolve("shrinking"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)) { channel =>
    channel.lock()
    val known = filesIn(folder).filter(Files.isDirectory(_)).filterNot(_.equals(pictures)).map(tree => (tree, Files.getLastModifiedTime(tree).toMillis))
    val used = mutable.HashSet[String]()
    var size = 0L
    for ((tree, _) <- known.sortBy((_, used) => -used)) {
      val ofTree = picturesOf(tree)
      size += ofTree.diff(used).iterator.map(hash => Files.size(pictureFile(hash))).sum
      if (size <= bytes || isYounger(tree, PictureStore.minutesInUse)) used ++= ofTree
      else {
        filesIn(tree).foreach(Files.deleteIfExists(_))
        Files.deleteIfExists(tree)
      }
    }
    // another program may have written a picture and not yet the text that names it
    filesIn(pictures).filterNot(file => used.contains(file.getFileName.toString) || isYounger(file, PictureStore.minutesToName)).foreach(Files.deleteIfExists(_))
  }

  private def picturesOf(tree: Path): Set[String] =
    filesIn(tree).filter(_.getFileName.toString.endsWith(".txt")).map(file => SceneShot.parse(Files.readString(file)).picture).filter(hash => Files.exists(pictureFile(hash))).toSet

  private def ofTree(tree: String): Path = folder.resolve(tree)

  private def pictureFile(hash: String): Path = pictures.resolve(hash)

  private def filesIn(of: Path): Array[Path] = Using.resource(Files.list(of))(_.iterator.asScala.toArray)

  /** one that is gone was a part of a picture, which has its name now */
  private def isYounger(file: Path, minutes: Long): Boolean = try {
    Files.getLastModifiedTime(file).toMillis > System.currentTimeMillis - minutes * 60_000
  } catch {
    case _: NoSuchFileException => true
  }

  /** @return whether it is there */
  private def touch(file: Path): Boolean = try {
    Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis))
    true
  } catch {
    case _: NoSuchFileException => false
  }

  /** whole or not at all, for who reads it meanwhile */
  private def replace(file: Path)(write: Path => Unit): Unit = {
    val beside = file.resolveSibling(s"${file.getFileName}.${ProcessHandle.current.pid}")
    write(beside)
    Files.move(beside, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
  }
}


private object PictureStore {
  private inline val scenes = "scenes"
  private inline val minutesToName = 5L
  /** between two uses by one run: a scene that is drawn, a commit that has to draw before it is compared with */
  private inline val minutesInUse = 60L
}
