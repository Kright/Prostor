package me.kright.prostor.natives

import org.lwjgl.system.Configuration
import org.scalatest.funsuite.AnyFunSuite

import java.io.File
import java.nio.file.attribute.FileTime
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** each run is a process of its own, for natives are loaded once in one */
class LwjglNativesSuite extends AnyFunSuite {
  private val all = System.getProperty("java.class.path").split(File.pathSeparator).toSeq

  test("natives that are not on the class path are named with their line for build.sbt, though another program has left them in the folder") {
    withCaches { caches =>
      assert(probe(caches, all) == "loaded")
      val message = probe(caches, all.filterNot(_.matches(".*lwjgl-stb-.*natives.*")))
      assert(message.startsWith("NativesException: no natives of lwjgl-stb on the class path"))
      assert(message.linesIterator.toSeq.last.matches("""libraryDependencies \+= "org.lwjgl" % "lwjgl-stb" % "\d+\.\d+\.\d+" % Runtime classifier "natives-(linux|windows)""""))
    }
  }

  test("the library that is missed is told, not the one that was asked for first") {
    withCaches { caches =>
      val message = probe(caches, all.filterNot(_.matches(".*lwjgl-\\d.*natives.*")))
      assert(message.startsWith("NativesException: no natives of lwjgl on the class path"))
    }
  }

  test("natives that are there and do not load are not told to be missing") {
    withCaches { caches =>
      val jar = Files.createDirectories(caches.resolve(s"broken/${NativesFolder.rootOfLwjgl}/stb"))
      Files.writeString(jar.resolve("liblwjgl_stb.so"), "no library")
      val message = probe(caches, caches.resolve("broken").toString +: all.filterNot(_.matches(".*lwjgl-stb-.*natives.*")))
      assert(message.startsWith("IllegalStateException: lwjgl-stb does not load, though its natives are on the class path"))
    }
  }

  test("programs that start at once where nothing is unpacked load whole libraries, all from the folder of the user") {
    for (_ <- 0 until 2) withCaches { caches =>
      val processes = Seq.fill(16)(start(caches, all, StartProbe.getClass.getName.stripSuffix("$")))
      val outputs = processes.map(_.inputReader)
      for (output <- outputs) assert(output.readLine() == "ready")
      for (process <- processes) Using.resource(process.outputWriter)(_.newLine())
      val told = outputs.map(_.readLine())
      assert(processes.map(_.waitFor()).forall(_ == 0), told)
      assert(told.distinct.size == 1 && Path.of(told.head).getParent.equals(caches.resolve("prostor")))
      assert(Using.resource(Files.list(Path.of(told.head)))(_.toList.asScala.map(_.getFileName.toString)).toSet ==
        Set(".lock", System.mapLibraryName("lwjgl"), System.mapLibraryName("lwjgl_stb")))
    }
  }

  test("a library is unpacked anew if it is not whole, and else left as it is") {
    withCaches { folder =>
      val name = System.mapLibraryName("lwjgl")
      val packed = classOf[Configuration[?]].getResource(s"/${NativesFolder.rootOfLwjgl}/$name")
      val bytes = Using.resource(packed.openStream())(_.readAllBytes())
      Files.write(folder.resolve(name), bytes.take(100_000))
      val file = UnpackedLibrary.of(packed, folder)
      assert(file.equals(folder.resolve(name)) && Files.readAllBytes(file).sameElements(bytes))
      Files.setLastModifiedTime(file, FileTime.fromMillis(1_000_000))
      UnpackedLibrary.of(packed, folder)
      assert(Files.getLastModifiedTime(file).toMillis == 1_000_000)
      assert(Using.resource(Files.list(folder))(_.count) == 1)
    }
  }

  test("programs with the same jars share a folder, wherever the jars lie") {
    def name(jars: String*): String =
      NativesFolder.nameOf(jars.map(jar => java.net.URI(s"jar:file:$jar!/${NativesFolder.rootOfLwjgl}").toURL))

    assert(name("/a/lwjgl-3-natives.jar", "/a/lwjgl-stb-3-natives.jar") == name("/b/c/lwjgl-stb-3-natives.jar", "/b/lwjgl-3-natives.jar"))
    assert(name("/a/lwjgl-3-natives.jar", "/a/lwjgl-stb-3-natives.jar") != name("/a/lwjgl-3-natives.jar"))
  }

  test("a new version of the engine with the same libraries unpacks nothing anew") {
    def name(ktx: String): String =
      NativesFolder.nameOf(Seq("lwjgl-3-natives.jar", ktx).map(jar => java.net.URI(s"jar:file:/a/$jar!/${NativesFolder.rootOfLwjgl}").toURL))

    assert(Seq("linux-0.1.0-20261228.101010-1", "linux").forall(version => name(s"prostor-ktx-natives-$version.jar") == name("prostor-ktx-natives-linux-0.1.0.jar")))
    assert(name("prostor-ktx-natives-linux-0.1.0.jar") != name("lwjgl-3-natives.jar"))
  }

  test("the example that runs is that of the README") {
    val example = Files.readString(Path.of("README.md")).split("```scala\n")(1).split("\n```")(0)
    assert(Files.readString(Path.of("src/test/scala/me/kright/prostor/natives/NativesProbe.scala")).contains(example))
  }

  private def withCaches(body: Path => Unit): Unit = {
    val root = Files.createTempDirectory("prostor-natives")
    try body(root) finally Using.resource(Files.walk(root))(_.sorted(java.util.Comparator.reverseOrder[Path]).forEach(Files.delete(_)))
  }

  private def probe(caches: Path, classPath: Seq[String]): String = {
    val process = start(caches, classPath, NativesProbe.getClass.getName.stripSuffix("$"))
    val text = new String(process.getInputStream.readAllBytes()).trim
    process.waitFor()
    text
  }

  private def start(caches: Path, classPath: Seq[String], main: String): Process = {
    val java = Path.of(System.getProperty("java.home"), "bin", "java").toString
    val builder = new ProcessBuilder(java, "--enable-native-access=ALL-UNNAMED", s"-Djava.io.tmpdir=$caches", "-XX:-UsePerfData",
      "-XX:-CreateCoredumpOnCrash", s"-XX:ErrorFile=$caches/crash", "-cp", classPath.mkString(File.pathSeparator), main).redirectError(ProcessBuilder.Redirect.DISCARD)
    builder.environment.put("XDG_CACHE_HOME", caches.toString)
    builder.environment.put("LOCALAPPDATA", caches.toString)
    builder.start()
  }
}
