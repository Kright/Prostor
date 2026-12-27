package me.kright.prostor.scenefile

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{LinearColor, Placement, SolidShape}
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import scala.collection.immutable.{ArraySeq, SortedMap}
import scala.util.Random

class LayoutSuite extends AnyFunSuite {
  private val yard = Layout.parse(TestYard.text)

  /** lines of `after` that `before` has not */
  private def newLines(before: Layout, after: Layout): Vector[String] = after.text.linesIterator.toVector.diff(before.text.linesIterator.toVector)

  test("text, a value and text again are the same to the letter") {
    assert(yard.text == TestYard.text)
  }

  test("what the lines say is in the value") {
    assert(yard.sky.nn == LayoutSky(latitude = 0.97, day = 172, hour = 17))
    assert(yard.model("post") == LayoutModel("post", "props/post.glb", lamps = ArraySeq(LayoutLamp("lantern", candela = 4000, kelvin = 2700, outer = 1.3))))
    assert(yard.model("red car") == LayoutModel("red car", "props/car.glb", materials = SortedMap("paint" -> LayoutMaterial(color = LinearColor(0.6, 0.02, 0.02)))))
    assert(yard.thing("slab").shape.nn == LayoutShape(SolidShape.Box, Pga3dVector(40, 0.2, 40), LayoutMaterial(LinearColor(0.3, 0.3, 0.28), roughness = 0.9)))
    assert(yard.thing("post-k3f9") == LayoutThing("post-k3f9", "post", Pga3dPoint(12.5, 0, -3), yaw = 1.5708, group = "yard/lights"))
    assert(yard.thing("start-2x7q") == LayoutThing("start-2x7q", at = Pga3dPoint(0, 0, 18), own = JsonText("""{"kind":"start"}""")))
    assert(yard.thing("post-k3f9").place == Placement.at(12.5, 0, -3, yaw = 1.5708))
  }

  test("a line written by hand keeps its spaces, the order of its fields, its zeros and its letters while other things change") {
    val byHand = Vector(
      """{ "at" : [1.50, 0.0, -3e0], "model": "post", "yaw": 0, "thing": "a" }""",
      """{"thing":"b","at":[0.123456789,1E-3,2],"own": {"n": [1.50, 1e5, null, true, "\u0041\n"], "": {}} }""",
      """{"thing":"c","at":[1,2,3],"scale":1.0,"bank":0,"own":"столб 🚗"}""")
    val made = Layout.parse(TestYard.and(byHand*))
    val changed = made.moved("slab", Placement.at(0, 5, 0)).withThing(LayoutThing("d", at = Pga3dPoint(0, 0, 0))).withoutThing("car-7m2q").withoutModel("red car").withSky(null)
    for (line <- byHand) assert(made.text.contains(line + "\n") && changed.text.contains(line + "\n"))
    assert(made.thing("b").own.nn.text == """{"n": [1.50, 1e5, null, true, "\u0041\n"], "": {}}""")
    assert(newLines(made, changed) == Vector("""{"thing":"d","at":[0,0,0]}""", """{"thing":"slab","box":[40,0.2,40],"material":{"color":[0.3,0.3,0.28],"roughness":0.9},"at":[0,5,0]}"""))
  }

  test("lines are sorted by name, models before things; empty ones, a return before the end of a line and a last line without an end are of no matter") {
    val shuffled = TestYard.lines.head +: new Random(1).shuffle(TestYard.lines.tail).flatMap(Vector(_, "", "  "))
    assert(Layout.parse(shuffled.mkString("\r\n")).text == TestYard.text)
  }

  test("a change writes one line and shares all others with the value before") {
    val moved = yard.moved("post-k3f9", Placement.at(13, 0, -3, yaw = 1.5708))
    assert(newLines(yard, moved) == Vector("""{"thing":"post-k3f9","model":"post","at":[13,0,-3],"yaw":1.5708,"group":"yard/lights"}"""))
    assert(yard.text == TestYard.text && moved.things.forall((name, thing) => name == "post-k3f9" || (thing eq yard.thing(name))) && (moved.models eq yard.models))
    assert(yard.moved("post-k3f9", yard.thing("post-k3f9").place) eq yard)
    assert((yard.withThing(yard.thing("slab")) eq yard) && (yard.withModel(yard.model("post")) eq yard))
  }

  test("lines are put into a layout that is there, new or in place of their names, in the form of the file; what says the same stays the same") {
    val next = yard.withLines("""{"sky": {"latitude":0.97,"day":172,"hour":17}}
        |
        |{"thing": "wall-1", "at": [0, 0, 3.0], "box": [6, 2.6, 0.2]}
        |{"thing":"post-k3f9","at":[1,0,1],"model":"tall post"}
        |{"model": "tall post", "file": "props/tall.glb"}
        |{ "thing":"slab","at":[0,-0.2,0.0],"box":[40,0.2,40],"material":{"color":[0.3,0.3,0.28],"roughness":0.90}}""".stripMargin)
    assert(newLines(yard, next) == Vector("""{"model":"tall post","file":"props/tall.glb"}""", """{"thing":"post-k3f9","model":"tall post","at":[1,0,1]}""", """{"thing":"wall-1","box":[6,2.6,0.2],"at":[0,0,3]}"""))
    assert((next.sky eq yard.sky) && (next.thing("slab") eq yard.thing("slab")) && (yard.withLines(TestYard.lines.tail.mkString("\r\n")) eq yard) && (yard.withLines("") eq yard))
  }

  test("any value is read back as it was written") {
    val random = new Random(3)
    val letters = "aя\"\\/ {}\t\n🚗<="
    def name(): String = "n" + String.valueOf(Array.fill(5)(letters.codePointAt(letters.offsetByCodePoints(0, random.nextInt(letters.codePointCount(0, letters.length))))).flatMap(Character.toChars(_).nn))
    def number(): Double = random.nextInt(6) match {
      case 0 => 0
      case 1 => random.nextInt(100)
      case 2 => random.nextGaussian() * 1e-7
      case 3 => random.nextGaussian() * 1e8
      case 4 => -0.0
      case _ => random.nextGaussian()
    }
    def share(): Double | Null = if (random.nextBoolean()) null else random.nextDouble()
    def color(): LinearColor | Null = if (random.nextBoolean()) null else LinearColor(random.nextDouble(), 0, 1e-9)
    def lamp(node: String | Null): LayoutLamp = {
      val isHot = random.nextBoolean()
      LayoutLamp(node, random.nextDouble() * 1e5, if (isHot) 1900 else null, reach = share(), color = if (isHot || random.nextBoolean()) null else LinearColor(random.nextDouble(), 1e-9, 0))
        .copy(inner = 0.1, outer = 0.1 + 1e-9 + random.nextDouble())
    }
    def material(): LayoutMaterial = LayoutMaterial(color(), share(), share(), color())

    var layout = Layout.empty(Path.of("")).withSky(LayoutSky(-0.3, 1, 0))
    for (_ <- 0 until 100) {
      val lamps = ArraySeq.fill(random.nextInt(3))(lamp(if (random.nextBoolean()) null else name()))
      layout = layout.withModel(LayoutModel(name(), "a/ b.glb", SortedMap.from(Vector.fill(random.nextInt(3))(name() -> material())), lamps))
    }
    val models = layout.models.keys.toVector
    for (_ <- 0 until 1000) {
      layout = layout.withThing(LayoutThing(name(), if (random.nextBoolean()) null else models(random.nextInt(models.size)), Pga3dPoint(number(), number(), number()), number(), number(), number(),
        scale = Math.exp(random.nextGaussian() * 5), group = if (random.nextBoolean()) null else name(), own = if (random.nextBoolean()) null else JsonText("[1, 2 ]")))
    }

    for (kind <- SolidShape.values; hasGrid <- Seq(false, true); _ <- 0 until 20) {
      val shape = LayoutShape(kind, Pga3dVector(random.nextDouble() + 1e-9, 1e-5, random.nextDouble() * 1e6 + 1), material(), hasGrid)
      layout = layout.withThing(LayoutThing(name(), at = Pga3dPoint(number(), number(), number()), yaw = number(), group = if (random.nextBoolean()) null else name(), shape = shape))
    }

    for (_ <- 0 until 100) layout = layout.withThing(LayoutThing(name(), at = Pga3dPoint(number(), number(), number()), pitch = number(), lamp = lamp(node = null)))

    val back = Layout.parse(layout.text)
    assert(back.things == layout.things && back.models == layout.models && back.sky.toString == layout.sky.toString && back.text == layout.text)
    assert(layout.text.count(_ == '\n') == layout.things.size + layout.models.size + 2)
  }

  test("numbers have no exponents, no needless zeros and no zero with a sign") {
    def written(x: Double): String = LayoutThing("a", at = Pga3dPoint(x, 0, 0)).line.stripPrefix("""{"thing":"a","at":[""").stripSuffix(",0,0]}")
    for ((x, text) <- Vector(0.0 -> "0", -0.0 -> "0", 1.0 -> "1", -3.0 -> "-3", 12.5 -> "12.5", 1e-5 -> "0.00001", 0.1 + 0.2 -> "0.30000000000000004", 1e9 -> "1000000000",
      -123456789.0625 -> "-123456789.0625", 1.2e-10 -> "0.00000000012")) assert(written(x) == text)
  }

  /** of the README, compiled only */
  def changeYard(): Unit = {
    val yard = Layout.read(Path.of("yard.jsonl"))
    val post = LayoutThing(yard.newName("post"), "post", Placement.at(12.5, 0, -3, yaw = 0.5))
    val next = yard.withThing(post).moved("slab", Placement.at(0, -0.1, 0))
    val starts = next.things.values.filter(_.own != null).map(_.place)
    next.write(Path.of("yard.jsonl"))
    println(starts)
  }

  test("the files of the README and of docs/editor.md are written as a save would write them") {
    for (document <- Vector("README.md", "../docs/editor.md").map(Path.of(_))) {
      if (!Files.exists(document)) cancel("no sources here")
      val file = Files.readString(document).split("```json\n")(1).split("```")(0)
      assert(Layout.parse(file, name = document.toString).text == file)
    }
  }

  test("a layout knows its folder, and a file is written whole") {
    val folder = Path.of("target", "layouts")
    Files.createDirectories(folder)
    val file = folder.resolve("yard.jsonl")
    Files.writeString(file, "what was there before")
    yard.write(file)
    val read = Layout.read(file)
    assert(Files.readString(file) == TestYard.text && read.text == TestYard.text)
    assert(read.fileOf(LayoutModel("a", "../props/a.glb")).toString == Path.of("target/props/a.glb").toAbsolutePath.toString)
    val names = Files.list(folder).map(_.getFileName.toString).toArray
    assert(names.length == 1)
  }

  test("for a file in another folder each model keeps its file by another way, and all other lines stay to the letter") {
    val folder = Path.of("/games/yard")
    val first = Layout.parse(TestYard.text, folder)
    val files = (layout: Layout) => layout.models.valuesIterator.map(layout.fileOf(_).toString).toSeq
    for ((other, way) <- Seq("/games/yard/night" -> "../props/post.glb", "/games" -> "yard/props/post.glb", "/tmp/a" -> "../../games/yard/props/post.glb")) {
      val there = first.inFolder(Path.of(other))
      assert(files(there) == files(first) && files(first).size == 2)
      assert(there.model("post").file == way)
      val (before, after) = (first.text.linesIterator.toSeq, there.text.linesIterator.toSeq)
      assert(before.zip(after).filter(_ != _).forall((line, _) => line.contains("\"file\"")) && before.size == after.size)
      assert(there.inFolder(folder).text == first.text && files(Layout.parse(there.text, Path.of(other))) == files(first))
    }
    assert(first.inFolder(folder) eq first)
    assert(first.wayTo(Path.of("/games/props/a.glb")) == "../props/a.glb")
  }

  test("steps in a file of another folder are of that folder each, and as many can be undone and done again") {
    val history = new EditHistory(yard)
    history.put(yard.moved("slab", Placement.at(1, 0, 0)), "move slab")
    history.put(yard, "back")
    history.undo()
    val there = history.inFolder(Path.of("/games"))
    assert(there.undone.nn == "move slab" && there.redone.nn == "back" && there.layout.text == history.layout.inFolder(Path.of("/games")).text)
    assert(there.undo().folder.equals(Path.of("/games")) && there.undone == null && history.undone.nn == "move slab")
  }

  test("what would not hold together is refused by name") {
    def refusal(action: => Any): String = String.valueOf(intercept[RuntimeException](action).getMessage)
    assert(refusal(yard.withoutModel("post")).contains("'post-k3f9'"))
    assert(refusal(yard.withThing(LayoutThing("a", "tree", Pga3dPoint(0, 0, 0)))).contains("'tree'"))
    assert(refusal(yard.moved("post", Placement.id)).contains("'post'"))
    assert(refusal(yard.withoutThing("post")).contains("'post'"))
    assert(refusal(yard.withoutModel("tree")).contains("there are post, red car"))
    for (place <- Vector(Placement.at(Double.NaN, 0, 0), Placement.at(0, 1e10, 0), Placement.at(0, 0, 0, yaw = Double.NaN), Placement.at(0, 0, 0, scale = Double.PositiveInfinity))) {
      assert(refusal(yard.moved("post-k3f9", place)).contains("'post-k3f9'"))
    }
    assert(refusal(JsonText("{\"a\":\n1}")).contains("line breaks"))
    for (text <- Vector("", "{", "[1,2", "{\"a\" 1}", "[1,]", "{\"a\":[1}}", "start", "1 2", "nul", "[" * 100_000)) assert(refusal(JsonText(text)).nonEmpty)
  }

  test("new names begin with what they are of, are not taken, and differ from one another") {
    val names = Iterator.iterate(yard)(layout => layout.withThing(LayoutThing(layout.newName("post", new Random(1)), at = Pga3dPoint(0, 0, 0)))).drop(100).next().things.keys.filter(_ != "post-k3f9").filter(_.startsWith("post-"))
    assert(names.size == 100 && names.forall(_.matches("post-[a-z2-9]{4}")))
  }

  test("the name of a copy is of the same kind; a word of four letters is no ending") {
    for (_ <- 0 until 100) {
      val name = yard.newName("post")
      assert(yard.newNameLike(name).matches("post-[a-z2-9]{4}") && yard.newNameLike(name) != name)
    }
    for (name <- Vector("wall-left", "post", "post-10", "post-K3F9")) assert(yard.newNameLike(name).matches(s"$name-[a-z2-9]{4}"), name)
  }

  test("undo and redo give the very values, a step after an undo forgets what was undone, and undo to the start is the file of the start") {
    val history = new EditHistory(yard)
    val first = yard.moved("slab", Placement.at(1, 0, 0))
    val second = first.withoutThing("slab")
    history.put(yard, "nothing")
    assert(history.undone == null && (history.undo() eq yard))
    history.put(first, "move slab")
    history.put(second, "delete slab")
    assert(history.undone.nn == "delete slab" && history.redone == null)
    assert((history.undo() eq first) && history.redone.nn == "delete slab" && (history.redo() eq second) && (history.redo() eq second))
    assert((history.undo() eq first) && (history.undo() eq yard) && (history.undo() eq yard) && history.layout.text == TestYard.text)
    history.put(second, "delete slab at once")
    assert(history.redone == null && (history.undo() eq yard))
  }
}
