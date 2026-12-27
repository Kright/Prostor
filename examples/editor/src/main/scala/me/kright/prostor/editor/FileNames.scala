package me.kright.prostor.editor

import me.kright.prostor.scenefile.{Layout, LayoutModel}

import java.nio.file.Path

/** Files of this disk by their names: for people, and as models of a scene. What of them is a model [[ModelKinds]] tells. */
private[editor] object FileNames {
  /** the ending of a file of a scene */
  val scene = ".jsonl"

  def isScene(file: Path): Boolean = endsWith(file, scene)

  def endsWith(file: Path, ending: String): Boolean = file.toString.toLowerCase.endsWith(ending)

  def nameOf(file: Path): String = String.valueOf(file.getFileName).nn

  /** The end of the way to a folder, for it tells more than the beginning, and `~` for the home.
   *
   * @param most letters */
  def shortened(folder: Path, most: Int): String = {
    val home = Path.of(System.getProperty("user.home"))
    val text = if (folder.startsWith(home)) Path.of("~").resolve(home.relativize(folder)).toString else folder.toString
    if (text.length <= most) text else s"…${text.takeRight(most - 1)}"
  }

  /** of a file, for people */
  def sizeText(bytes: Long): String = if (bytes >= 1e9) f"${bytes / 1e9}%.1f GB" else if (bytes >= 1e5) f"${bytes / 1e6}%.1f MB" else f"${bytes / 1e3}%.1f kB"

  /** The one that the scene has of this file, else a new one by the name of the file.
   *
   * @param file whole and normal
   * @return null if there is no way to it from the folder of the scene: on Windows it is on another drive */
  def modelOf(layout: Layout, file: Path): LayoutModel | Null = {
    val known = layout.models.valuesIterator.find(model => layout.fileOf(model).equals(file))
    known.getOrElse {
      val kind = nameOf(file).replaceFirst("\\.[^.]*$", "").nn
      val name = (Iterator(kind) ++ Iterator.from(2).map(number => s"$kind $number")).find(!layout.models.contains(_)).get
      try LayoutModel(name, layout.wayTo(file)) catch { case _: IllegalArgumentException => null }
    }
  }

  /** what is told when [[modelOf]] gives none */
  def noWayTo(file: Path): String = s"no way leads from the scene to $file: copy it beside the scene first"
}
