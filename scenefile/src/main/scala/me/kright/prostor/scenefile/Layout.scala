package me.kright.prostor.scenefile

import me.kright.prostor.model.Placement

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, StandardCopyOption}
import java.util.NoSuchElementException
import scala.collection.immutable.TreeMap
import scala.util.Random

/** What stands where in a world: an immutable value, and the text of its file, a line for each thing. A change makes another value that shares all the rest, so to keep many of them is cheap,
 * and what is the same object in two of them has not changed.
 *
 * @param folder of its file, from which it names those of models
 * @param sky    null: that of the program
 * @param models by name, as [[things]]; the model of a thing is always here */
final class Layout private[scenefile](val folder: Path, val sky: LayoutSky | Null, val models: TreeMap[String, LayoutModel], val things: TreeMap[String, LayoutThing]) {
  /** in place of the one before */
  def withSky(sky: LayoutSky | Null): Layout = if (sky eq this.sky) this else new Layout(folder, sky, models, things)

  /** a new one, or in place of the one of this name */
  def withThing(thing: LayoutThing): Layout = {
    val model = thing.model
    if (model != null && !models.contains(model)) throw new IllegalArgumentException(s"$thing is of the model '$model', which is not in the layout: give that first, `withModel`")
    if (things.get(thing.name).exists(_ eq thing)) this else new Layout(folder, sky, models, things.updated(thing.name, thing))
  }

  /** a new one, or in place of the one of this name, for all things of it */
  def withModel(model: LayoutModel): Layout =
    if (models.get(model.name).exists(_ eq model)) this else new Layout(folder, sky, models.updated(model.name, model), things)

  /** Lines as those of the file, without the first one: each is new, or in place of the one of its name. All of them or none.
   *
   * @throws LayoutException with the number of the line in `text`, and what to do */
  def withLines(text: String): Layout = new LayoutReader("lines", folder).readInto(this, text)

  def withoutThing(name: String): Layout = {
    thing(name)
    new Layout(folder, sky, models, things.removed(name))
  }

  def withoutModel(name: String): Layout = {
    model(name)
    val using = things.valuesIterator.filter(thing => thing.model != null && thing.model == name).map(_.name).toVector
    if (using.nonEmpty) throw new IllegalArgumentException(s"the model '$name' is that of ${using.size} things, '${using.head}' for one: take them away first")
    new Layout(folder, sky, models.removed(name), things)
  }

  /** @param place in the world, rounded as by [[LayoutThing.moved]] */
  def moved(name: String, place: Placement): Layout = withThing(thing(name).moved(place))

  def thing(name: String): LayoutThing = things.getOrElse(name, throw new NoSuchElementException(s"no thing of the ${things.size} is called '$name'"))

  def model(name: String): LayoutModel = models.getOrElse(name, throw new NoSuchElementException(s"no model is called '$name', there are ${models.keysIterator.mkString(", ")}"))

  def fileOf(model: LayoutModel): Path = folder.resolve(model.file).normalize

  /** The `file` of a [[LayoutModel]], from the folder of this layout.
   *
   * @throws IllegalArgumentException if no way leads there: on Windows from one drive to another */
  def wayTo(file: Path): String = Layout.whole(folder).relativize(Layout.whole(file)).toString.replace('\\', '/')

  /** The same for a file in another folder, before [[write]] there: each model is of the file that it was of, by the way from there; every other line stays to the letter.
   *
   * @throws IllegalArgumentException as [[wayTo]] */
  def inFolder(folder: Path): Layout =
    if (folder.equals(this.folder)) this else withFiles(folder)(model => Layout.empty(folder).wayTo(fileOf(model)))

  /** of another folder, and each model's file by another way; a line whose way is the same stays as it is */
  private[scenefile] def withFiles(folder: Path)(wayOf: LayoutModel => String): Layout =
    models.valuesIterator.foldLeft(new Layout(folder, sky, models, things)) { (layout, model) =>
      val way = wayOf(model)
      if (way == model.file) layout else layout.withModel(model.copy(file = way))
    }

  /** A name for one more thing, `post-k3f9`: two people who add things at a time get different ones, and lines in different places of the file. */
  def newName(kind: String, random: Random = Random): String =
    Iterator.continually(s"$kind-${Layout.letters(random)}").find(!things.contains(_)).get

  /** For a copy: that of `post-k3f9` is `post-…` too, and that of `wall-left` is `wall-left-…`. */
  def newNameLike(name: String): String = newName(Layout.ending.replaceFirstIn(name, ""))

  /** of its file: the lines of the sky, of models and of things, by name */
  def text: String = {
    val lines = Iterator(Layout.firstLine) ++ Option(sky).iterator.map(_.line) ++ models.valuesIterator.map(_.line) ++ things.valuesIterator.map(_.line)
    lines.mkString("", "\n", "\n")
  }

  /** All of it or nothing: a program that ends in the middle leaves the file of before. The files of models are named as from [[folder]]: into another one goes `inFolder(there).write(…)`. */
  def write(file: Path): Unit = {
    val beside = file.resolveSibling(s"${file.getFileName}.${ProcessHandle.current.pid}.part")
    try {
      Files.writeString(beside, text)
      Files.move(beside, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally Files.deleteIfExists(beside)
  }

  override def toString: String = s"a layout of ${things.size} things"
}


object Layout {
  given CanEqual[Layout | Null, Null] = CanEqual.derived

  /** of the text; an older one is read too and written as this one */
  inline val version = 1

  private[scenefile] val firstLine = s"""{"layout":$version}"""

  def empty(folder: Path): Layout = new Layout(folder, sky = null, TreeMap.empty, TreeMap.empty)

  /** @throws LayoutException with the number and the text of the line, and what to do */
  def read(file: Path): Layout =
    new LayoutReader(String.valueOf(file.getFileName).nn, whole(file).getParent.nn).read(Files.readAllBytes(file))

  /** @param name for errors */
  def parse(text: String, folder: Path = Path.of(""), name: String = "layout"): Layout = new LayoutReader(name, folder).read(text.getBytes(UTF_8))

  private[scenefile] def whole(path: Path): Path = path.toAbsolutePath.normalize

  /** Without those that are taken one for another when read aloud or by eye. A digit is among them always: so an ending of ours is told from a word. */
  private def letters(random: Random): String = {
    val known = "abcdefghijkmnpqrstuvwxyz23456789"
    Iterator.continually(String.valueOf(Array.fill(4)(known(random.nextInt(known.length))))).find(_.exists(_.isDigit)).get
  }

  /** by [[letters]] */
  private val ending = "-(?=[a-z]*[2-9])[a-km-np-z2-9]{4}$".r
}
