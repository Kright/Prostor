package me.kright.prostor.scenefile

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Where the files of a scene go when they are collected: those of its folder and below it to the same places, others into `models`, each under the name of its folder.
 *
 * @param home   the folder of the scene, whole and normal, as the others
 * @param models the files of its models */
private final class CollectedWays(home: Path, models: ArraySeq[Path]) {
  private val (inside, outside) = models.map(_.getParent.nn).distinct.partition(_.startsWith(home))
  /** folders outside, but those that are in another of them, with their new ways */
  private val roots: ArraySeq[(folder: Path, way: String)] = {
    val taken = mutable.HashSet.from(inside.flatMap(folder => CollectedWays.beginOf(home.relativize(folder))))
    outside.filterNot(folder => outside.exists(other => !other.equals(folder) && folder.startsWith(other))).sorted.map { folder =>
      val name = Option(folder.getFileName).fold("root")(_.toString)
      val free = (Iterator(name) ++ Iterator.from(2).map(number => s"$name-$number")).map(name => s"${CollectedWays.folder}/$name").find(way => taken.add(way.toLowerCase)).get
      (folder = folder, way = free)
    }
  }

  /** @param model that needs the file, which lies beside it or below */
  def wayOf(file: Path, model: Path): String =
    if (model.startsWith(home)) CollectedWays.text(home.relativize(file))
    else {
      val root = roots.find(root => model.startsWith(root.folder)).get
      s"${root.way}/${CollectedWays.text(root.folder.relativize(file))}"
    }
}


private object CollectedWays {
  private val folder = "models"

  private def text(way: Path): String = way.toString.replace('\\', '/')

  /** `models/kenney` of `Models/kenney/houses`: on some disks these are the same folder */
  private def beginOf(way: Path): Option[String] = Option.when(way.getNameCount >= 2)(text(way.subpath(0, 2)).toLowerCase)
}
