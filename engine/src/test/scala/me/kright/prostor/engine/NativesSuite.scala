package me.kright.prostor.engine

import org.scalatest.funsuite.AnyFunSuite

import java.io.File
import java.nio.file.{Files, Path}
import java.util.concurrent.TimeUnit
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** each test is a process of its own, for natives are loaded once in one */
class NativesSuite extends AnyFunSuite {
  test("a program unpacks its natives into the caches of the user, none into the common temporary folder") {
    withFolders { (caches, common) =>
      val from = run(caches, common)
      val folders = namesIn(caches.resolve("prostor"))
      assert(folders.size == 2 && folders.exists(_.startsWith("imgui-")) && folders.exists(_.startsWith("lwjgl-3.")))
      val ofLwjgl = caches.resolve("prostor").resolve(folders.find(_.startsWith("lwjgl-")).get)
      assert(from == ofLwjgl.toString && namesIn(ofLwjgl).exists(_.contains("shaderc")) && namesIn(common).isEmpty)
      if (caches.getFileSystem.supportedFileAttributeViews.contains("posix")) {
        assert(Files.getPosixFilePermissions(ofLwjgl).asScala.forall(_.name.startsWith("OWNER")))
      }
      assert(run(caches, common) == from && namesIn(common).isEmpty)
    }
  }

  test("a folder the program has named itself stays") {
    withFolders { (caches, common) =>
      val own = common.resolve("own")
      assert(run(caches, common, s"-Dorg.lwjgl.system.SharedLibraryExtractPath=$own") == own.toString)
      val named = run(caches, common, "-Dorg.lwjgl.system.SharedLibraryExtractDirectory=named")
      assert(named.startsWith(common.resolve("named").toString))
      assert(!namesIn(caches.resolve("prostor")).exists(_.startsWith("lwjgl-")))
    }
  }

  for (library <- ArraySeq("lwjgl", "lwjgl-vma", "lwjgl-shaderc", "lwjgl-meshoptimizer", "prostor-ktx", "lwjgl-stb", "lwjgl-glfw", "imgui-java")) {
    test(s"without the natives of $library a program ends with the line for build.sbt that brings them") {
      withFolders { (caches, common) =>
        val natives = s".*/$library(-\\d[^/]*)?-natives-[^/]*"
        val (without, left) = System.getProperty("java.class.path").split(File.pathSeparator).partition(_.matches(natives))
        val text = fail(caches, common, left.mkString(File.pathSeparator), if (library == "lwjgl-glfw") Seq("window") else Seq("model"))
        val line = s"""NativesException: no natives of $library.*\\nlibraryDependencies \\+= "[^"]+" % "$library[^"]*" % "([^"]+)" % Runtime""".r.unanchored
        text match {
          case line(version) if library == "prostor-ktx" => assert(without.length == 2 && "<that of prostor-import>".equals(version))
          case line(version) => assert(without.length == 2 && without.forall(_.contains(version)))
          case _ => fail(text)
        }
      }
    }
  }

  for ((what, arguments) <- ArraySeq("a model without a window" -> Seq("model"), "a window" -> Seq("window"))) {
    test(s"Java has nothing to warn of at the start of a program with $what") {
      if (arguments.contains("window")) requireDisplay()
      withFolders { (caches, common) =>
        val (exitCode, text) = start(caches, common, System.getProperty("java.class.path"), options = Seq.empty, arguments)
        assert(exitCode == 0 && !text.contains("WARNING"), text)
      }
    }
  }

  test("a program with a window is told once to name a collector of garbage, one that names it and one without a window are not") {
    requireDisplay()
    withFolders { (caches, common) =>
      def timesTold(arguments: Seq[String], options: String*): Int = {
        val (exitCode, text) = start(caches, common, System.getProperty("java.class.path"), options, arguments)
        assert(exitCode == 0, text)
        text.linesIterator.count(_.contains("start it with -XX:+UseZGC"))
      }

      assert(timesTold(Seq("window")) == 1)
      assert(timesTold(Seq("window"), "-XX:+UseZGC") == 0 && timesTold(Seq("window"), "-XX:+UseG1GC") == 0)
      assert(timesTold(Seq.empty) == 0)
    }
  }

  test("a backend of memory that the program has named itself stays, and Java warns of that of LWJGL") {
    withFolders { (caches, common) =>
      val options = Seq("-Dorg.lwjgl.system.memoryBackend=legacy")
      assert(start(caches, common, System.getProperty("java.class.path"), options, arguments = Seq.empty)._2.contains("sun.misc.Unsafe has been called"))
    }
  }

  test("ImGui called without panels is an error with the cure in it, not the end of the process") {
    withFolders { (caches, common) =>
      assert(fail(caches, common, System.getProperty("java.class.path"), Seq("no panels")).contains("make the app with `panels = true`"))
    }
  }

  private def requireDisplay(): Unit =
    if ("".equals(System.getenv("DISPLAY"))) cancel("no display for a window: PROSTOR_TEST_DISPLAY")

  private def withFolders(body: (Path, Path) => Unit): Unit = {
    val root = Files.createTempDirectory("prostor-natives")
    try body(Files.createDirectory(root.resolve("caches")), Files.createDirectory(root.resolve("common")))
    finally Using.resource(Files.walk(root))(_.sorted(java.util.Comparator.reverseOrder[Path]).forEach(Files.delete(_)))
  }

  /** @return the last line it has printed */
  private def run(caches: Path, common: Path, options: String*): String = {
    val (exitCode, text) = start(caches, common, System.getProperty("java.class.path"), options, arguments = Seq.empty)
    assert(exitCode == 0, text)
    text.linesIterator.toSeq.last
  }

  /** @return what it has printed; an exception has ended it, and no signal */
  private def fail(caches: Path, common: Path, classPath: String, arguments: Seq[String]): String = {
    val (exitCode, text) = start(caches, common, classPath, options = Seq.empty, arguments)
    assert(exitCode == 1, text)
    text
  }

  private def start(caches: Path, common: Path, classPath: String, options: Seq[String], arguments: Seq[String]): (Int, String) = {
    val java = Path.of(System.getProperty("java.home"), "bin", "java").toString
    val command = Seq(java, "--enable-native-access=ALL-UNNAMED", s"-Djava.io.tmpdir=$common", "-XX:-UsePerfData", "-XX:-CreateCoredumpOnCrash",
      s"-XX:ErrorFile=$common/crash.log") ++ options ++ Seq("-cp", classPath, "me.kright.prostor.engine.NativesTestProgram") ++ arguments
    val builder = new ProcessBuilder(command*).redirectErrorStream(true)
    builder.environment.put("XDG_CACHE_HOME", caches.toString)
    builder.environment.put("LOCALAPPDATA", caches.toString)
    val process = builder.start()
    val text = new String(process.getInputStream.readAllBytes()).trim
    assert(process.waitFor(60, TimeUnit.SECONDS), text)
    if (process.exitValue == NativesTestProgram.noDevice) cancel(text)
    (process.exitValue, text)
  }

  private def namesIn(folder: Path): Seq[String] = Using.resource(Files.list(folder))(_.iterator.asScala.map(_.getFileName.toString).toList)
}
