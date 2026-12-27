package me.kright.prostor

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import scala.jdk.StreamConverters.*
import scala.util.Using

/** The names and defaults that a `README.md` of a module, `docs/faults.md` and `docs/code-style.md` tell are those of the code. In a listing that begins with "```scala signatures" what stands in brackets are parameters with their
 * defaults, `…` in place of the last ones that are left out, and what stands after `x.name =` is the value it has at the start. */
class ReadmeNamesSuite extends AnyFunSuite {
  private val root = Path.of("").toAbsolutePath
  private val folders = BuildModules.of(Files.readString(root.resolve("build.sbt"))).map(module => root.resolve(module.folder))
  private val readmes = (folders :+ root.resolve("examples")).map(_.resolve("README.md")).filter(Files.exists(_)).sorted ++ Vector("docs/faults.md", "docs/code-style.md").map(root.resolve(_))
  /** by the folder of their module */
  private val sources = (root +: folders).map(folder => folder -> filesOf(folder.resolve("src"), 30).filter(isText).map(new SourceText(_))).toMap
  private val words = (sources.values.flatten.map(_.text) ++ (filesOf(root.resolve("tools"), 1) :+ root.resolve("build.sbt")).filter(Files.isRegularFile(_)).map(Files.readString))
    .flatMap("""\w+""".r.findAllIn(_)).toSet

  test("a name in backticks of a README is a word of the sources") {
    val unknown = for {
      readme <- readmes
      quoted <- """`([^`]+)`""".r.findAllMatchIn(ReadmeNames.withoutListings(Files.readString(readme))).map(_.group(1).nn).distinct
      // `Run:` is a word of a report
      if !quoted.contains('/') && !quoted.contains(".md") && !quoted.endsWith(":")
      name <- """(?<![\w.-])[A-Za-z_]\w*|(?<=[A-Za-z_)]\.)[A-Za-z_]\w*""".r.findAllIn(quoted.replaceAll("\"[^\"]*\"|\\w+…", "").nn)
      if !words.contains(name)
    } yield s"${root.relativize(readme)}: `$quoted`, $name"

    assert(unknown.isEmpty, unknown.mkString("\n", "\n", "\n"))
  }

  test("a README is for who uses the module: at most 14 000 bytes, and the rest is in DESIGN.md, which it names") {
    for (readme <- readmes) {
      assert(Files.size(readme) <= 14_000, root.relativize(readme))
      if (Files.exists(readme.resolveSibling("DESIGN.md"))) assert(Files.readString(readme).contains("`DESIGN.md`"), root.relativize(readme))
    }
  }

  test("a listing of a README is code of a suite, line by line") {
    val known = sources.values.flatten.flatMap(file => ReadmeNames.linesOf(file.text)).toSet
    val unknown = for {
      readme <- readmes
      listing <- """(?ms)^```scala\n(.*?)^```""".r.findAllMatchIn(Files.readString(readme)).map(_.group(1).nn)
      line <- ReadmeNames.linesOf(listing)
      if !known.contains(line)
    } yield s"${root.relativize(readme)}: $line"

    assert(unknown.isEmpty, unknown.mkString("\n", "\n", "\n"))
  }

  test("signatures in a README have the parameters, types and defaults of the code") {
    val wrong = for {
      readme <- readmes
      own = sources.getOrElse(readme.getParent, Vector.empty).filter(_.isMain)
      all = own ++ sources.values.flatten.filter(_.isMain)
      line <- ReadmeNames.signatures(Files.readString(readme))
      problem = ReadmeNames.problemOf(line, own, all)
      if problem.nonEmpty
    } yield s"${root.relativize(readme)}: $line\n    $problem"

    assert(wrong.isEmpty, wrong.mkString("\n", "\n", "\n"))
  }

  test("a parameter that is not there, another default, one that is not told and a member nobody has are found") {
    val file = new SourceText("Fan.scala", isMain = true, "final class Fan(val blades: Int, speed: Double = 1.5, name: String | Null = null) {\n  var tilt: Double = 0.2\n  def turn(by: Double): Unit = ()\n}")
    def problem(line: String): String = ReadmeNames.problemOf(line, Vector(file), Vector(file))

    assert(Seq("new Fan(blades, speed = 1.5, name = null)", "Fan(blades: Int, …)", "fan.turn(by): Unit", "fan.tilt = 0.2", "fan.tilt: Double").forall(problem(_).isEmpty))
    assert(Seq("new Fan(blades, speed = 2, name = null)", "Fan(blades)", "Fan(wings, …)", "Fan(blades: Long, …)", "fan.spin(by)", "fan.turn(by): Int", "fan.tilt = 0.3", "fan.tilt: Int", "fan.lean = 1").forall(problem(_).nonEmpty))
  }

  private def isText(path: Path): Boolean = """.*\.(scala|glsl|vert|frag|comp)""".r.matches(path.toString)

  private def filesOf(directory: Path, depth: Int): Vector[Path] =
    Using.resource(Files.walk(directory, depth))(_.toScala(Vector))
}


private final class SourceText(val name: String, val isMain: Boolean, whole: String) {
  val text: String = whole.replaceAll("""(?s)/\*.*?\*/""", "").nn.replaceAll("""(?m)(^|\s)//.*$""", "").nn

  def this(path: Path) = this(path.getFileName.toString, path.toString.contains("/src/main/"), Files.readString(path))
}


private final case class Parameter(name: String, kind: String, default: String) derives CanEqual {
  override def toString: String = name + (if (kind.isEmpty) "" else s": $kind") + (if (default.isEmpty) "" else s" = $default")
}


private final case class Signature(parameters: Vector[Parameter], result: String) derives CanEqual {
  override def toString: String = parameters.mkString("(", ", ", ")") + result
}


private object ReadmeNames {
  private val call = """(?:new )?(?:\w+\.)*(\w+)(\(.*)""".r
  private val made = """new (\w+)""".r
  private val member = """(?:\w+\.)+(\w+)(: [^=]+?)?(?: = (.*))?""".r

  def withoutListings(readme: String): String = readme.replaceAll("""(?ms)^\s*```.*?^\s*```""", "").nn

  /** without comments, indents and the margins of texts */
  def linesOf(code: String): Vector[String] =
    code.split('\n').map(_.replaceFirst("""(^|\s+)//.*$""", "").nn.replaceFirst("""^\s*\|?\s*""", "").nn.stripTrailing.nn).filter(_.nonEmpty).toVector

  /** one after another, without their comments */
  def signatures(readme: String): Vector[String] =
    """(?ms)^```scala signatures\n(.*?)^```""".r.findAllMatchIn(readme).flatMap { listing =>
      listing.group(1).nn.replaceAll("""(?m)\s*//.*$""", "").nn.replaceAll("""(?<=[,(])\n\s*""", " ").nn.split("""\n|; """).nn.map(_.nn.trim.nn).filter(_.nonEmpty)
    }.toVector

  /** nothing if the code has it */
  def problemOf(line: String, own: Vector[SourceText], all: Vector[SourceText]): String = line match {
    case call(name: String, rest: String) =>
      val told = signatureOf(rest)
      val known = declared(name, all)
      if (known.exists(isTold(_, told))) "" else if (known.isEmpty) s"nobody declares $name("
      else Seq(declared(name, own), known).find(_.nonEmpty).get.distinct.mkString("the code: ", "\n    the code: ", "")
    case made(name: String) => if (all.exists(file => s"\\bclass $name\\b".r.findFirstIn(file.text).nonEmpty)) "" else s"nobody declares $name"
    case member(name: String, kind, value) =>
      val starts = own.flatMap(file => s"""\\bvar (?:current|chosen)?(?i:$name)(?:: [^=\\n]+)? = (.*)""".r.findAllMatchIn(file.text)).map(_.group(1).nn.trim.nn)
      val declaration = s"""\\b(def|val|var|case|object) $name\\b""" + Option(kind).fold("")(kind => java.util.regex.Pattern.quote(kind).nn)
      if (!all.exists(file => declaration.r.findFirstIn(file.text).nonEmpty)) s"nobody declares $name${Option(kind).getOrElse("")}"
      else if (Option(value).forall(value => starts.exists(isSame(_, value)))) "" else s"at the start it is ${starts.mkString(" or ")}"
    case _ => "neither a call nor a member"
  }

  private def isTold(known: Signature, told: Signature): Boolean = {
    val shown = told.parameters.takeWhile(_.name != "…")
    (shown.size == known.parameters.size || shown.size < told.parameters.size) && shown.size <= known.parameters.size &&
      (told.result.isEmpty || told.result == known.result) && known.parameters.zip(shown).forall { (has, says) =>
        has.name == says.name && (says.kind.isEmpty || isSame(has.kind, says.kind)) && isSame(has.default, says.default)
      }
  }

  private def isSame(code: String, told: String): Boolean =
    code == told || (told.nonEmpty && code.endsWith(s".$told")) || (code.toDoubleOption.nonEmpty && code.toDoubleOption == told.toDoubleOption)

  /** of all that has the name: methods, classes, and `apply` and `this` in the file of a class */
  private def declared(name: String, files: Vector[SourceText]): Vector[Signature] =
    for {
      file <- files
      names = if (file.name == s"$name.scala") s"$name|apply|this" else name
      found <- s"""\\b(?:def|class|case|trait) (?:$names)\\b(?:\\[[^(]*\\])?(?: private(?:\\[\\w+\\])?)?(?=\\()""".r.findAllMatchIn(file.text)
    } yield signatureOf(file.text.substring(found.end).nn)

  /** of the brackets at the beginning, but for those of `using` */
  private def signatureOf(text: String): Signature =
    if (!text.startsWith("(")) Signature(Vector.empty, """^: [^={\n]+""".r.findFirstIn(text).fold("")(_.trim.nn)) else {
      val end = 1 + text.indices.drop(1).find(i => depth(text, i) == 0).getOrElse(text.length - 1)
      val inside = text.substring(1, Math.max(end - 1, 1)).nn
      val next = signatureOf(text.substring(end).nn.replaceFirst("""^\s+(?=\()""", "").nn)
      if (inside.startsWith("using ")) next else Signature(separate(inside).map(parameterOf) ++ next.parameters, next.result)
    }

  private def depth(text: String, end: Int): Int =
    text.substring(0, end + 1).nn.foldLeft(0)((sum, c) => if ("([{".contains(c)) sum + 1 else if (")]}".contains(c)) sum - 1 else sum)

  private def separate(inside: String): Vector[String] = {
    val commas = inside.indices.filter(i => inside(i) == ',' && depth(inside, i) == 0)
    (-1 +: commas).zip(commas :+ inside.length).map((before, comma) => inside.substring(before + 1, comma).nn.trim.nn).filter(_.nonEmpty).toVector
  }

  private def parameterOf(text: String): Parameter = {
    val (declaration, default) = text.indexOf(" = ") match {
      case -1 => (text, "")
      case at => (text.substring(0, at).nn, text.substring(at + 3).nn.trim.nn)
    }
    val colon = declaration.indexOf(':')
    val name = if (colon < 0) declaration else declaration.substring(0, colon).nn
    Parameter(name.split(' ').last.trim.nn, if (colon < 0) "" else declaration.substring(colon + 1).nn.replaceAll("""\s+""", " ").nn.trim.nn, default)
  }
}
