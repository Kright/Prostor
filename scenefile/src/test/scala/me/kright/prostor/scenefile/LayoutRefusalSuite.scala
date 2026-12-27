package me.kright.prostor.scenefile

import org.scalatest.funsuite.AnyFunSuite

import java.nio.charset.StandardCharsets.{ISO_8859_1, UTF_8}
import java.nio.file.{Files, Path}
import scala.util.Random

class LayoutRefusalSuite extends AnyFunSuite {
  private def refusal(text: String): LayoutException = intercept[LayoutException](Layout.parse(text, name = "yard.jsonl"))

  /** as the ninth line */
  private def refuses(line: String, words: String*): Unit = test(s"refused: $line") {
    val refused = refusal(TestYard.and(line))
    assert(refused.line == 9 && refused.text == line && String.valueOf(refused.getMessage).startsWith("yard.jsonl, line 9: ") && String.valueOf(refused.getMessage).contains(line))
    for (word <- words) assert(refused.problem.contains(word), refused.problem)
  }

  refuses("""{"thing":"a","at":[1,2,3],"colour":1}""", "\"colour\"", "a save would lose it", "letter 35")
  refuses("""{"thing":"я","at":[1,2,3],"цвет":1}""", "\"цвет\"", "letter 33")
  refuses("""{"thing":"a","at":[1,2,3],"pyramid":[1,1,1]}""", "\"pyramid\"")
  refuses("""{"thing":"a","at":[1,2,3],"box":[1,1,1],"cone":[1,1,1]}""", "a box and a cone")
  refuses("""{"thing":"a","model":"post","box":[1,1,1],"at":[1,2,3]}""", "'post'", "a box")
  refuses("""{"thing":"a","ball":[1,1,1],"at":[1,2,3],"scale":2}""", "a ball", "the scale 2.0")
  refuses("""{"thing":"a","ramp":[1,0,1],"at":[1,2,3]}""", "a ramp of", "above 0")
  refuses("""{"thing":"a","cylinder":[1,1],"at":[1,2,3]}""", "three numbers")
  refuses("""{"thing":"a","at":[1,2,3],"grid":true}""", "'a'", "no shape")
  refuses("""{"thing":"a","model":"post","at":[1,2,3],"material":{"roughness":1}}""", "no shape")
  refuses("""{"model":"crate","box":[1,1,1],"material":{"color":[0.4,0.3,0.1]}}""", "no box", "take this line away", """{"thing":"crate-1","box":[1,1,1],"material":{"color":[0.4,0.3,0.1]},"at":[0,0,0]}""", "\"scale\"")
  refuses("""{"model":"a","file":"a.glb","box":[1,1,1]}""", "no box")
  refuses("""{"model":"a","file":"a.glb","material":{}}""", "\"material\"")
  refuses("""{"model":"a","file":"a.glb","materials":{"paint":{"colour":[1,1,1]}}}""", "\"colour\"")
  refuses("""{"model":"a","file":"a.glb","materials":{"paint":{},"paint":{}}}""", "two materials 'paint'")
  refuses("""{"model":"a","file":"a.glb","lamps":[{"candela":1,"colour":1}]}""", "\"colour\"")
  refuses("""{"camera":"a"}""", "\"thing\", \"model\" or \"sky\"")
  refuses("""{"layout":1}""", "tells what it is")
  refuses("""{"sky":{"latitude":0.97,"day":172,"hour":17}}""", "a second sky")
  refuses("""{"thing":"slab","at":[0,0,0]}""", "the thing 'slab' is there twice", "in line 7", "another name")
  refuses("""{"model":"post","file":"a.glb"}""", "the model 'post' is there twice", "in line 3")
  refuses("""{"thing":"a","model":"tree","at":[0,0,0]}""", "'tree'", "merge")
  refuses("""{"thing":"a","at":[0,0,0],"at":[1,0,0]}""", "duplicated field \"at\"")
  refuses("""{"thing":"a"}""", "\"at\"")
  refuses("""{"model":"a"}""", "\"file\"")
  refuses("""{"thing":"","at":[0,0,0]}""", "without a name")
  refuses("""{"thing":"a","at":[0,0]}""", "three numbers")
  refuses("""{"thing":"a","at":[0,0,0,0]}""", "three numbers")
  refuses("""{"thing":"a","at":[0,0,1e400]}""", "'a'", "finite")
  refuses("""{"thing":"a","at":[0,0,NaN]}""", "illegal number")
  refuses("""{"thing":"a","at":[0,0,0],"yaw":1e999}""", "finite")
  refuses("""{"thing":"a","at":[0,0,0],"scale":0}""", "not above 0")
  refuses("""{"thing":"a","at":[0,0,0],"scale":-1}""", "not above 0")
  refuses("""{"thing":"a","at":[0,0,0],"own":{"kind":start}}""", "JSON")
  refuses("""{"thing":"a","at":[0,0,0]""", "end of input")
  refuses("""{"thing":"a","at":[0,0,0]},""", "end of input")
  refuses("""{"thing":"a","box":[1,0,1],"at":[1,2,3]}""", "above 0")
  refuses("""{"thing":"a","box":[1,1,1],"material":{"roughness":2},"at":[1,2,3]}""", "from 0 to 1")
  refuses("""{"thing":"a","box":[1,1,1],"material":{"color":[-1,1,1]},"at":[1,2,3]}""", "color")
  refuses("""{"model":"a","file":"props\\a.glb"}""", "with /")
  refuses("""{"model":"a","file":"/props/a.glb"}""", "another machine")
  refuses("""{"model":"a","file":"C:/props/a.glb"}""", "another machine")
  refuses("""{"model":"a","file":"a.glb","lamps":[{"candela":-1}]}""", "candela")
  refuses("""{"model":"a","file":"a.glb","lamps":[{"candela":1,"kelvin":100}]}""", "1667")
  refuses("""{"model":"a","file":"a.glb","lamps":[{"candela":1,"outer":4}]}""", "radians")
  refuses("""{"model":"a","file":"a.glb","lamps":[{"candela":1,"inner":0.7,"outer":0.7}]}""", "less than `outer`")
  refuses("""{"model":"a","file":"a.glb","lamps":[{"candela":1,"inner":0.7}]}""", "no `outer`")
  refuses("""{"model":"a","file":"a.glb","lamps":[{"candela":1,"inner":-0.1,"outer":0.7}]}""", "0 or more")
  refuses("""{"thing":"a","lamp":{"candela":1,"kelvin":2700,"color":[1,0,0]},"at":[1,2,3]}""", "2700.0 K", "leave one of them")
  refuses("""{"thing":"a","lamp":{"candela":1,"color":[0,0,0]},"at":[1,2,3]}""", "not all of them 0")
  refuses("""{"thing":"a","lamp":{"candela":1,"color":[1,-1,0]},"at":[1,2,3]}""", "0 and more")
  refuses("""{"thing":"a","lamp":{"kelvin":2700},"at":[1,2,3]}""", "\"candela\"")
  refuses("""{"thing":"a","lamp":{"candela":1,"cone":1},"at":[1,2,3]}""", "\"cone\"", "a save would lose it")
  refuses("""{"thing":"a","lamp":{"candela":1},"at":[1,2,3],"scale":2}""", "'a' is a lamp", "the scale 2.0", "`candela` and `outer`")
  refuses("""{"thing":"a","lamp":{"candela":1,"node":"bulb"},"at":[1,2,3]}""", "'bulb'", "only one of a model")
  refuses("""{"thing":"a","model":"post","lamp":{"candela":1},"at":[1,2,3]}""", "'post'", "a line of its own")
  refuses("""{"thing":"a","box":[1,1,1],"lamp":{"candela":1},"at":[1,2,3]}""", "a box", "a line of its own")
  refuses("""{"thing":"a","lamp":{"candela":1},"at":[1,2,3],"material":{"roughness":1}}""", "no shape")
  refuses("a tree", "an object")
  for (mark <- Vector("<<<<<<< HEAD", "||||||| base", "=======", ">>>>>>> theirs")) refuses(mark, "a merge of git", "delete the marks")

  test("a newer version is refused, with what to do, and so is a file that does not tell its version") {
    val newer = refusal("""{"layout":2,"units":"feet"}""")
    assert(newer.line == 1 && newer.problem.contains("newer program"))
    assert(refusal("""{"layout":2}""").problem.contains("version 2"))
    assert(refusal("""{"layout":0}""").problem.contains("begins with"))
    assert(refusal("\n" + TestYard.lines(2)).line == 2)
    for (text <- Vector("", "\n \n", TestYard.lines.tail.mkString("\n"))) assert(refusal(text).problem.contains("""begins with {"layout":1}"""))
  }

  test("a sky is refused as all else is") {
    for ((sky, word) <- Vector("""{"latitude":1,"day":1,"hour":1,"month":3}""" -> "\"month\"", """{"latitude":57,"day":1,"hour":1}""" -> "radians", """{"latitude":1,"day":0,"hour":1}""" -> "the day 0",
      """{"latitude":1,"day":1,"hour":25}""" -> "the hour 25", """{"latitude":1,"day":1}""" -> "\"hour\"")) {
      val refused = refusal(s"""{"layout":1}\n{"sky":$sky}""")
      assert(refused.line == 2 && refused.problem.contains(word))
    }
  }

  test("the first of several mistakes is told, and a long line is cut in the message alone") {
    val long = s"""{"thing":"${"a" * 5000}","at":[]}"""
    val refused = refusal(TestYard.and(long, "nothing"))
    assert(refused.line == 9 && refused.text == long && String.valueOf(refused.getMessage).length < 1000)
  }

  test("letters that are not UTF-8 are refused with their line: a save would make others of them") {
    val file = Path.of("target", "latin.jsonl")
    Files.write(file, (TestYard.text.getBytes(UTF_8) ++ "{\"thing\":\"M\u00fcll\",\"at\":[0,0,0]}\n".getBytes(ISO_8859_1)))
    val refused = intercept[LayoutException](Layout.read(file))
    assert(refused.line == 9 && refused.problem.contains("UTF-8") && refused.file == "latin.jsonl")
  }

  test("whatever is spoilt in a file is read or refused with its line") {
    val random = new Random(8)
    val letters = "{}[]\",:01-eE.\\ntu\u0000 я<=>"
    for (_ <- 0 until 20_000) {
      val spoilt = new StringBuilder(TestYard.text)
      for (_ <- 0 to random.nextInt(3)) {
        val at = random.nextInt(spoilt.length)
        random.nextInt(3) match {
          case 0 => spoilt.setCharAt(at, letters(random.nextInt(letters.length)))
          case 1 => spoilt.deleteCharAt(at)
          case _ => spoilt.insert(at, letters(random.nextInt(letters.length)))
        }
      }
      try {
        val read = Layout.parse(spoilt.toString)
        assert(Layout.parse(read.text).text == read.text)
      } catch {
        case e: LayoutException => assert(e.line >= 1 && e.line <= 10)
      }
    }
  }

  test("of lines for a layout that is there none is taken if one is refused, and its number is that among them") {
    val yard = Layout.parse(TestYard.text)
    def refusal(lines: String*): LayoutException = intercept[LayoutException](yard.withLines(lines.mkString("\n")))

    val good = """{"thing":"a","at":[1,2,3]}"""
    assert(refusal(good, "", """{"thing":"b","at":[1,2]}""").getMessage.nn.startsWith("lines, line 3: "))
    assert(refusal(good, """{"thing":"b","model":"tower","at":[1,2,3]}""").getMessage.nn.contains("line 2: the thing 'b' is of the model 'tower', which is not in the layout: put its line too"))
    assert(refusal(good, good).problem.contains("there twice, in line 1 too"))
    assert(refusal("""{"layout":1}""").problem.contains("which tells what it is"))
  }
}
