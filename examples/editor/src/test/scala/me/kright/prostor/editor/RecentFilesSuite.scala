package me.kright.prostor.editor

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}

class RecentFilesSuite extends AnyFunSuite {
  private val folder = Files.createTempDirectory(Files.createDirectories(Path.of("target", "recent")), "list").toAbsolutePath

  private def scene(name: String): Path = Files.writeString(folder.resolve(name), "{\"layout\":1}\n")

  private def namesOf(recent: RecentFiles): Seq[String] = recent.there.map(FileNames.nameOf)

  private val Seq(a, b, c) = Seq("a.jsonl", "b.jsonl", "двор 3.jsonl").map(scene): @unchecked

  test("the newest is the first and none is there twice; the next start knows them, and two editors at a time lose none of each other") {
    val file = folder.resolve("a new folder/recent-scenes")
    val (one, other) = (new RecentFiles(file), new RecentFiles(file))
    assert(one.there.isEmpty)
    one.add(a)
    one.add(b)
    one.add(a)
    assert(namesOf(one) == Seq("a.jsonl", "b.jsonl"))
    other.add(c)
    assert(namesOf(other) == Seq("двор 3.jsonl", "a.jsonl", "b.jsonl") && namesOf(new RecentFiles(file)) == namesOf(other))
  }

  test("a file that is gone is left out, and is back when it is; there are 12 at most, scenes and models together") {
    val recent = new RecentFiles(folder.resolve("gone"))
    val gone = scene("gone.jsonl")
    recent.add(gone)
    recent.add(a)
    Files.delete(gone)
    assert(namesOf(recent) == Seq("a.jsonl"))
    scene("gone.jsonl")
    assert(namesOf(recent) == Seq("a.jsonl", "gone.jsonl"))
    for (i <- 0 until 20) recent.add(scene(if (i % 2 == 0) s"$i.jsonl" else s"$i.glb"))
    assert(recent.there.size == 12 && namesOf(recent).take(2) == Seq("19.glb", "18.jsonl"))
  }

  test("a list that is broken, a folder, or cannot be written is no error") {
    val broken = folder.resolve("broken")
    Files.write(broken, Array[Byte](-1, -2, 0, 10) ++ s"relative.jsonl\n\n$a\n$a\n".getBytes)
    assert(namesOf(new RecentFiles(broken)) == Seq("a.jsonl"))
    for (file <- Seq(folder, a.resolve("under a file"))) {
      val recent = new RecentFiles(file)
      recent.add(b)
      assert(namesOf(recent) == Seq("b.jsonl"))
    }
    val ofRun = new RecentFiles(null)
    ofRun.add(b)
    assert(namesOf(ofRun) == Seq("b.jsonl"))
  }
}
