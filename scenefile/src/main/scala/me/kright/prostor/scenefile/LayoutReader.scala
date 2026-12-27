package me.kright.prostor.scenefile

import com.github.plokhotnyuk.jsoniter_scala.core.*
import me.kright.prostor.scenefile.LayoutJson.given

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Path
import scala.collection.immutable.TreeMap
import scala.collection.mutable

/** Nothing is left out in silence: the next save would lose it.
 *
 * @param file for errors */
private[scenefile] final class LayoutReader(file: String, folder: Path) {
  private var isBegun = false
  private var sky: LayoutSky | Null = null
  private val models = mutable.HashMap[String, LayoutModel]()
  private val things = mutable.HashMap[String, LayoutThing]()
  /** of models and of things, by the words for errors */
  private val numbers = mutable.HashMap[String, Int]()

  def read(bytes: Array[Byte]): Layout = {
    readLines(textOf(bytes))
    if (!isBegun) throw refusal(1, "", s"it is empty: a layout begins with ${Layout.firstLine}")

    requireModels(models.contains, "which has no line, perhaps lost in a merge: give it back, or delete this one")
    new Layout(folder, sky, TreeMap.from(models), TreeMap.from(things))
  }

  /** Into a layout that is there, so without a first line. They are written as a program writes them, and what says the same as before stays the same object. */
  def readInto(before: Layout, text: String): Layout = {
    isBegun = true
    readLines(text)
    requireModels(name => models.contains(name) || before.models.contains(name), "which is not in the layout: put its line too")
    val itsSky = sky
    val under = if (itsSky == null || before.sky.equals(itsSky)) before else before.withSky(itsSky.copy())
    val withModels = models.valuesIterator.filterNot(model => before.models.get(model.name).contains(model)).foldLeft(under)((layout, model) => layout.withModel(model.copy()))
    things.valuesIterator.filterNot(thing => before.things.get(thing.name).contains(thing)).foldLeft(withModels)((layout, thing) => layout.withThing(thing.copy()))
  }

  private def readLines(text: String): Unit = {
    for ((whole, i) <- text.split('\n').iterator.zipWithIndex) {
      val line = whole.stripSuffix("\r")
      if (!line.isBlank) try readLine(line, i + 1) catch {
        case e: JsonReaderException => throw refusal(i + 1, line, explained(LayoutLine.problemOf(e, line)), e)
        case e: IllegalArgumentException => throw refusal(i + 1, line, String.valueOf(e.getMessage), e)
      }
    }
  }

  private def requireModels(isThere: String => Boolean, problem: String): Unit = {
    for (thing <- things.valuesIterator.toVector.sortBy(thing => numbers(thing.toString))) {
      val model = thing.model
      if (model != null && !isThere(model)) throw refusal(numbers(thing.toString), thing.line, s"$thing is of the model '$model', $problem")
    }
  }

  private def readLine(line: String, number: Int): Unit = {
    if (LayoutReader.marks.exists(line.startsWith)) {
      throw refusal(number, line, "a merge of git has stopped here: between <<<<<<< and >>>>>>> keep the lines that are right, and delete the marks")
    }
    val fields = LayoutJson.read(line)(using LayoutReader.namesOfFields)
    if (!isBegun) {
      if (!fields.contains("layout")) throw refusal(number, line, s"a layout begins with ${Layout.firstLine}")
      requireVersion(line, number)
      isBegun = true
    }
    else if (fields.contains("thing")) enter(LayoutJson.read[LayoutThing](line).readFrom(line), number)(things.put(_, _))(_.name)
    else if (fields.contains("model")) {
      if (fields.contains("box")) throw refusal(number, line, LayoutReader.aboutBox)
      enter(LayoutJson.read[LayoutModel](line).readFrom(line), number)(models.put(_, _))(_.name)
    }
    else if (fields.contains("sky")) {
      if (sky != null) throw refusal(number, line, "a second sky: delete one of the lines")
      sky = LayoutJson.read[SkyLine](line).sky.readFrom(line)
    }
    else throw refusal(number, line, """a line has "thing", "model" or "sky", which tells what it is""")
  }

  private def enter[T](made: T, number: Int)(put: (String, T) => Option[T])(nameOf: T => String): Unit = {
    for (before <- put(nameOf(made), made)) {
      throw new IllegalArgumentException(s"$made is there twice, in line ${numbers(before.toString)} too: delete one of the two, or give it another name")
    }
    numbers(made.toString) = number
  }

  private def requireVersion(line: String, number: Int): Unit = {
    val version = LayoutJson.read[FirstLine](line).layout
    if (version > Layout.version) throw refusal(number, line, s"it is of the version $version, and this program knows those up to ${Layout.version}: take a newer program")
    if (version < 1) throw refusal(number, line, s"there is no version $version: a layout begins with ${Layout.firstLine}")
  }

  private def explained(problem: String): String =
    if (!problem.startsWith("unexpected field")) problem
    else s"$problem: correct its name, or take the newer program that has written it, for a save would lose it"

  /** a byte that is no letter would be another one after a save */
  private def textOf(bytes: Array[Byte]): String = {
    val from = ByteBuffer.wrap(bytes)
    try UTF_8.newDecoder.decode(from).toString catch {
      case e: CharacterCodingException =>
        val before = new String(bytes, 0, from.position, UTF_8)
        val start = before.lastIndexOf('\n') + 1
        throw refusal(before.count(_ == '\n') + 1, before.substring(start), "what follows is not UTF-8: save the file in that encoding", e)
    }
  }

  private def refusal(number: Int, line: String, problem: String, cause: Throwable | Null = null): LayoutException = new LayoutException(file, number, line, problem, cause)
}


private object LayoutReader {
  private val aboutBox = """a model is of a "file" and no box: take this line away, and write the box and its material in the line of each of its things in place of "model", """ +
    """{"thing":"crate-1","box":[1,1,1],"material":{"color":[0.4,0.3,0.1]},"at":[0,0,0]}, with the "scale" of the thing in the size; each of its "lamps" becomes a thing with a "lamp""""
  private val marks = Vector("<<<<<<<", "|||||||", "=======", ">>>>>>>")

  private val namesOfFields: JsonValueCodec[List[String]] = new JsonValueCodec[List[String]] {
    override def nullValue: List[String] = Nil

    override def decodeValue(in: JsonReader, default: List[String]): List[String] = {
      var names = List.empty[String]
      LayoutJson.eachField(in) { name =>
        names ::= name
        in.skip()
      }
      names
    }

    override def encodeValue(value: List[String], out: JsonWriter): Unit = throw new UnsupportedOperationException("it is only read")
  }
}


private final case class FirstLine(layout: Int)
