package me.kright.prostor

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*

class HiddenDisplaySuite extends AnyFunSuite {
  // no number that a hidden display may get: on a computer without a desktop it is the first, :0
  private val desktop = Map("DISPLAY" -> ":54321", "WAYLAND_DISPLAY" -> "wayland-0", "XDG_SESSION_TYPE" -> "wayland")

  test("what tools/hidden-display starts sees the hidden display alone, whatever the desktop is") {
    val out = Files.createTempFile("prostor-hidden-display", ".txt")
    try {
      val builder = new ProcessBuilder(Path.of("tools/hidden-display").toAbsolutePath.toString, "env").redirectOutput(out.toFile)
      builder.environment.putAll(desktop.asJava)
      val exitCode = builder.start().waitFor()
      if (exitCode == 2) cancel("there is no Xvfb")
      assert(exitCode == 0)

      val seen = Files.readAllLines(out).asScala.map(_.split("=", 2)).collect { case Array(name, value) => name -> value }.toMap
      assert(seen("DISPLAY").startsWith(":") && seen("DISPLAY") != desktop("DISPLAY"))
      assert(seen("PROSTOR_TEST_DISPLAY") == seen("DISPLAY"))
      assert(seen("WAYLAND_DISPLAY").isEmpty)
      assert(seen("XDG_SESSION_TYPE") == "x11")
    } finally Files.delete(out)
  }
}
