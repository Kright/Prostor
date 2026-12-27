package me.kright.prostor.scenefile

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.Placement
import org.scalatest.funsuite.AnyFunSuite

import java.io.IOException
import java.nio.file.{Files, Path}

/** by `git merge-file`, as git itself merges a file that two branches have changed */
class LayoutMergeSuite extends AnyFunSuite {
  private val start = {
    val yard = Layout.parse(TestYard.text)
    (1 to 40).foldLeft(yard)((layout, i) => layout.withThing(LayoutThing(f"tree-${('a' + i % 26).toChar}$i%02d", "post", Pga3dPoint(i, 0, 0))))
  }

  private def merged(ours: Layout, theirs: Layout): (text: String, conflicts: Int) = {
    val folder = Files.createDirectories(Path.of("target", "merge"))
    val files = for ((name, layout) <- Vector("ours" -> ours, "base" -> start, "theirs" -> theirs)) yield {
      val file = folder.resolve(name)
      layout.write(file)
      file.toString
    }
    val out = folder.resolve("merged")
    val conflicts = try new ProcessBuilder((Vector("git", "merge-file", "-p") ++ files)*).redirectOutput(out.toFile).start().waitFor() catch {
      case e: IOException => cancel(s"no git here: $e")
    }
    (text = Files.readString(out), conflicts = conflicts)
  }

  test("two branches that move, add, delete and repaint different things merge by themselves into what both wanted") {
    val ours = start.moved("tree-h07", Placement.at(7, 0, 7)).withThing(LayoutThing("mast-w4t8", "post", Pga3dPoint(5, 0, 5))).withoutThing("tree-z25")
    val theirs = start.withModel(LayoutModel("red car", "props/bus.glb")).withThing(LayoutThing("tree-qx3m", "post", Pga3dPoint(9, 0, 9)))
      .withThing(start.thing("start-2x7q").copy(own = JsonText("""{"kind":"end"}""")))
    val (text, conflicts) = merged(ours, theirs)
    val both = Layout.parse(text)
    assert(conflicts == 0 && both.text == text)
    assert(both.things.size == start.things.size + 1 && both.thing("tree-h07").at.z == 7 && !both.things.contains("tree-z25") && both.things.contains("mast-w4t8") && both.things.contains("tree-qx3m"))
    assert(both.model("red car") == theirs.model("red car") && both.thing("start-2x7q").own.nn.text.contains("end"))
  }

  test("one thing moved by both is a conflict, and the file is refused by the line of its mark until one is chosen") {
    val (text, conflicts) = merged(start.moved("tree-h07", Placement.at(1, 0, 1)), start.moved("tree-h07", Placement.at(2, 0, 2)))
    assert(conflicts == 1)
    val refused = intercept[LayoutException](Layout.parse(text))
    assert(refused.text.startsWith("<<<<<<<") && refused.line == 1 + text.linesIterator.indexWhere(_.startsWith("<<<<<<<")))
    val chosen = text.linesIterator.filterNot(line => line.startsWith("<<<") || line.startsWith("===") || line.startsWith(">>>") || line.contains("[2,0,2]")).mkString("\n")
    assert(Layout.parse(chosen).thing("tree-h07").at.x == 1)
  }

  test("a model that one deletes and of which the other adds a thing merges without a conflict, and the thing is refused") {
    val ours = start.withoutThing("car-7m2q").withoutModel("red car")
    val theirs = start.withThing(LayoutThing("zebra-4h6p", "red car", Pga3dPoint(0, 0, 0)))
    val (text, conflicts) = merged(ours, theirs)
    assert(conflicts == 0)
    val refused = intercept[LayoutException](Layout.parse(text))
    assert(refused.text == theirs.thing("zebra-4h6p").line && refused.problem.contains("'red car'"))
  }

  test("two who change neighbours in the file have a conflict, and with a line between them none") {
    def conflicts(other: String): Int = merged(start.moved("tree-h07", Placement.at(1, 0, 1)), start.moved(other, Placement.at(2, 0, 2))).conflicts
    val names = start.things.keys.toVector
    val at = names.indexOf("tree-h07")
    assert(conflicts(names(at + 1)) == 1 && conflicts(names(at + 2)) == 0)
  }

  test("two who add neighbours in the file have a conflict, and to keep both is right") {
    val (text, conflicts) = merged(start.withThing(LayoutThing("wall-a", at = Pga3dPoint(1, 0, 0))), start.withThing(LayoutThing("wall-b", at = Pga3dPoint(2, 0, 0))))
    assert(conflicts == 1)
    val both = Layout.parse(text.linesIterator.filter(_.startsWith("{")).mkString("\n"))
    assert(both.things.contains("wall-a") && both.things.contains("wall-b"))
  }
}
