package me.kright.prostor

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import scala.jdk.StreamConverters.*
import scala.sys.process.Process
import scala.util.Using

class DocumentsSuite extends AnyFunSuite {
  private val root = Path.of("").toAbsolutePath
  private val topDirectories = list(root).filter(Files.isDirectory(_)).map(_.getFileName.toString)
    .filter(name => !name.startsWith(".") && name != "target")

  /** What git does not track are somebody's notes, and nothing is asked of them. An unpacked archive has no repository: all of it is read. */
  private val isTracked: Path => Boolean =
    if (Files.exists(root.resolve(".git"))) {
      Process(Seq("git", "ls-files", "-z"), root.toFile).!!.split('\u0000').toVector.map(root.resolve(_)).toSet
    } else _ => true

  // of the root, of docs/ and of the modules
  private val documents =
    (list(root) ++ topDirectories.flatMap(name => list(root.resolve(name))) ++ list(root.resolve("examples")).filter(Files.isDirectory(_)).flatMap(list))
      .filter(path => path.toString.endsWith(".md") && isTracked(path))

  test("AGENTS.md has at most 80 lines") {
    assertAtMostLines(root.resolve("AGENTS.md"), 80)
  }

  test("a document in docs/ has at most 200 lines") {
    documents.filter(_.startsWith(root.resolve("docs"))).foreach(assertAtMostLines(_, 200))
  }

  test("a relative link outside listings leads to a file") {
    val relativeLink = """\]\((?!\w+:|#)([^)#\s]+)""".r

    val broken = for {
      document <- documents
      link <- relativeLink.findAllMatchIn(withoutListings(document)).map(_.group(1).nn)
      if !Files.exists(document.resolveSibling(link))
    } yield s"${root.relativize(document)}: $link"

    assert(broken.isEmpty)
  }

  test("the anchor of a link is a heading of its document") {
    val anchored = """\]\(((?!\w+:)[^)#\s]*)#([^)\s]+)\)""".r

    val broken = for {
      document <- documents
      link <- anchored.findAllMatchIn(withoutListings(document))
      target = if (link.group(1).nn.isEmpty) document else document.resolveSibling(link.group(1))
      if !Files.exists(target) || !anchorsOf(target).contains(link.group(2))
    } yield s"${root.relativize(document)}: ${link.matched}"

    assert(broken.isEmpty)
  }

  test("a path in backticks exists, from its document or from the root, if it ends in .md or begins with a top directory; " +
    "AGENTS.local.md and the folder `private` may be absent") {
    val inBackticks = """`([^`\s]+)`""".r

    val broken = for {
      document <- documents
      path <- inBackticks.findAllMatchIn(Files.readString(document)).map(_.group(1).nn)
      if path.endsWith(".md") || topDirectories.exists(name => path.startsWith(s"$name/"))
      if path != "AGENTS.local.md"
      if !path.startsWith("private/") || Files.exists(root.resolve("private").resolve("README.md"))
      // elsewhere it is that of any module
      if path != "DESIGN.md" || Files.isDirectory(document.resolveSibling("src/main"))
      if !Files.exists(document.resolveSibling(path)) && !Files.exists(root.resolve(path))
    } yield s"${root.relativize(document)}: $path"

    assert(broken.isEmpty)
  }

  test("the build of a program in README.md names the versions of build.sbt; tools/library-trial runs it") {
    val readme = Files.readString(root.resolve("README.md"))
    val build = Files.readString(root.resolve("build.sbt"))

    def ofBuild(key: String): String = s"""ThisBuild / $key := "(.*)"""".r.findFirstMatchIn(build).get.group(1).nn

    assert(readme.contains(s"""\nscalaVersion := "${ofBuild("scalaVersion")}""""))
    assert(readme.contains(s"""\nlibraryDependencies += "me.kright" %% "prostor-engine" % "${ofBuild("version")}""""))
    assert(Files.readString(root.resolve("remote/README.md")).contains(s"""\nlibraryDependencies += "me.kright" %% "prostor-remote" % "${ofBuild("version")}""""))
    assert(readme.contains(s"sbt ${Files.readString(root.resolve("project/build.properties")).trim.stripPrefix("sbt.version=")} "))
  }

  private def withoutListings(document: Path): String =
    """(?ms)^\s*```.*?^\s*```""".r.replaceAllIn(Files.readString(document), "")

  /** as GitHub makes them of headings */
  private def anchorsOf(document: Path): Vector[String] =
    """(?m)^#+ (.*)$""".r.findAllMatchIn(withoutListings(document))
      .map(_.group(1).nn.toLowerCase.nn.replaceAll("""[^\p{L}\p{N}_ -]""", "").nn.trim.nn.replace(' ', '-').nn).toVector

  private def list(directory: Path): Vector[Path] =
    Using.resource(Files.list(directory))(_.toScala(Vector))

  private def assertAtMostLines(document: Path, limit: Int): Unit = {
    val lines = Files.readAllLines(document).size
    assert(lines <= limit, s"lines in ${root.relativize(document)}")
  }
}
