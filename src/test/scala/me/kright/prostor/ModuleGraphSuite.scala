package me.kright.prostor

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import scala.jdk.StreamConverters.*
import scala.util.Using

/** The modules stand on each other as `build.sbt` declares, as the sources use it and as `docs/architecture.md` tells. By the texts alone: a use is a package that is named. */
class ModuleGraphSuite extends AnyFunSuite {
  private val root = Path.of("").toAbsolutePath
  private val modules = BuildModules.of(Files.readString(root.resolve("build.sbt")))
  private val published = modules.filter(module => module.isPublished)

  private val folders = modules.map(module => module.name -> root.resolve(module.folder)).toMap
  /** The shortest that its files name: the others are below it. A module of natives alone has none. */
  private val packages = modules.flatMap { module =>
    val named = sourcesOf(module.name, "main").flatMap(file => """(?m)^package ([\w.]+)$""".r.findFirstMatchIn(Files.readString(file))).map(_.group(1).nn)
    named.minByOption(_.length).map(module.name -> _)
  }.toMap

  private def sourcesOf(module: String, use: String): Vector[Path] = {
    val folder = folders(module).resolve(s"src/$use/scala")
    if (Files.exists(folder)) Using.resource(Files.walk(folder))(_.toScala(Vector)).filter(Files.isRegularFile(_)) else Vector.empty
  }

  private def foldersThatSee(dependency: BuildDependency): Vector[String] = dependency.of match {
    case "compile" => Vector("main")
    case "testkit" => Vector("testkit", "test")
    case other => Vector(other)
  }

  private def namesPackageOf(other: String, module: String, use: String): Boolean = {
    val named = s"""\\b${packages(other).replace(".", "\\.")}\\b""".r
    sourcesOf(module, use).exists(file => named.findFirstIn(Files.readString(file)).nonEmpty)
  }

  test("a module stands on no other for nothing: the sources that see it by `build.sbt` name it") {
    assert(modules.size > 20)
    val needless = for {
      module <- modules
      dependency <- module.dependencies
      if dependency.of != "runtime" && packages.contains(dependency.module)
      if !foldersThatSee(dependency).exists(namesPackageOf(dependency.module, module.name, _))
    } yield s"${module.name}: ${dependency.module} % \"${dependency.of}->${dependency.on}\""

    assert(needless.isEmpty)
  }

  test("nobody waits for the suites of another module: what suites share is in `src/testkit`, where no suite is, for none is run from there") {
    assert(modules.flatMap(_.dependencies).exists(_.on == "testkit"))
    val waits = for (module <- modules; dependency <- module.dependencies if dependency.on == "test") yield s"${module.name}: ${dependency.module}"
    assert(waits.isEmpty)

    val suite = """(?m)^(?:final )?class \w+(?:Suite|Benchmark)\b""".r
    val lost = modules.flatMap(module => sourcesOf(module.name, "testkit")).filter(file => suite.findFirstIn(Files.readString(file)).nonEmpty)
    assert(lost.isEmpty)
  }

  test("allocations are counted in suites named so, for by that name `build.sbt` gives them their JVM; a SpeedSuite may bound them roughly") {
    val counting = modules.flatMap(module => sourcesOf(module.name, "test")).filter(file => """\b(?:ThreadAllocations|\w*AllocationTests)\b""".r.findFirstIn(Files.readString(file)).nonEmpty)
    val elsewhere = counting.filter(_.toString.endsWith("Suite.scala")).filterNot(file => """(?:Allocation|Speed)Suite\.scala$""".r.findFirstIn(file.toString).nonEmpty)
    assert(counting.size > 30 && elsewhere.isEmpty)
  }

  test("the code of a module names no package of one that stands on it") {
    def standsOn(module: BuildModule): Set[String] = {
      val direct = module.dependencies.filter(_.of == "compile").map(_.module).toSet
      direct ++ modules.filter(below => direct.contains(below.name)).flatMap(standsOn)
    }

    val wrong = for {
      upper <- modules
      lower <- standsOn(upper).toVector.sorted
      if namesPackageOf(upper.name, lower, "main")
    } yield s"$lower names ${upper.name}"

    assert(wrong.isEmpty)
  }

  test("the table of modules in docs/architecture.md is that of `build.sbt`") {
    val rows = """(?m)^\| ([^|]*`prostor-[^|]*) \|.*\| ([^|]*) \|$""".r.findAllMatchIn(Files.readString(root.resolve("docs/architecture.md"))).toVector
    val projects = Map("import" -> "importer", "ktx-natives-linux" -> "ktxLinux", "ktx-natives-windows" -> "ktxWindows",
      "acoustics-natives-linux" -> "acousticsLinux", "acoustics-natives-windows" -> "acousticsWindows")
    val quoted = """`(?:prostor-)?([a-z0-9-]+)`""".r

    def modulesIn(cell: String): Vector[String] = quoted.findAllMatchIn(cell).map(_.group(1).nn).toVector.map(name => projects.getOrElse(name, name))

    val told = for (row <- rows) yield (built = modulesIn(row.group(1).nn), on = row.group(2).nn)
    assert(told.flatMap(_.built).sorted == published.map(_.name).sorted)

    for ((row, number) <- told.zipWithIndex; name <- row.built) {
      val declared = published.filter(_.name == name).flatMap(_.dependencies).filter(_.of == "compile").map(_.module).toSet
      if (row.on.startsWith("all below but")) {
        val below = told.drop(number + 1).flatMap(_.built).toSet -- modulesIn(row.on)
        assert(declared.subsetOf(below), name)
        assert(below.subsetOf(declared ++ published.filter(module => declared.contains(module.name)).flatMap(_.dependencies).map(_.module)), name)
      } else assert(modulesIn(row.on).toSet == declared, name)
    }
  }
}
