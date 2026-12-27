package me.kright.prostor.imgui

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.attribute.{FileTime, PosixFilePermission}
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*

class ImGuiLibrarySuite extends AnyFunSuite {
  test("the natives are unpacked once, whole, and never written over: another process may run from them") {
    ImGuiLibrary.load()
    val directory = Path.of(System.getProperty("imgui.library.path").nn)
    val files = Files.list(directory).nn.toArray.collect { case file: Path => file }
    assert(files.length == 1)
    val packed = classOf[imgui.ImGui].getResource(s"/io/imgui/java/native-bin/${files(0).getFileName}").nn.openConnection.nn.getContentLengthLong
    assert(Files.size(files(0)) == packed)

    val marked = 1_000_000L
    Files.setLastModifiedTime(files(0), FileTime.fromMillis(marked))
    System.clearProperty("imgui.library.path")
    ImGuiLibrary.load()
    assert(Files.getLastModifiedTime(files(0)).toMillis == marked && System.getProperty("imgui.library.path") == directory.toString)
  }

  test("the natives are unpacked where no other user can put theirs") {
    ImGuiLibrary.load()
    val directory = Path.of(System.getProperty("imgui.library.path").nn)
    assert(!directory.startsWith(Path.of(System.getProperty("java.io.tmpdir").nn)))
    if (!directory.getFileSystem.supportedFileAttributeViews.contains("posix")) cancel("no permissions of POSIX here")
    val others = Set(PosixFilePermission.GROUP_WRITE, PosixFilePermission.OTHERS_WRITE)
    assert(Files.getPosixFilePermissions(directory).nn.asScala.intersect(others).isEmpty)
    assert(Files.getOwner(directory).nn.getName == System.getProperty("user.name"))
  }
}
