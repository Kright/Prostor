package me.kright.prostor

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}

/** What goes to a public repository stays there for good, so it goes by a list. */
class PublishedModulesSuite extends AnyFunSuite {
  private val modules = BuildModules.of(Files.readString(Path.of("build.sbt")))
  private val published = modules.filter(module => module.isPublished)

  test("only the modules named here are published") {
    val named = Vector("engine", "glfw", "glsl", "gltf", "imgui", "importer", "inspector", "ktxLinux", "ktxWindows", "light", "loading", "model", "monitors", "natives", "raytracing", "remote", "scene",
      "scenefile", "sky", "smoke", "stars", "text", "tone", "tracks", "view", "vulkan")

    assert(published.map(_.name).sorted == named)
  }

  test("nothing in `examples` is published, and nothing that is published stands on it") {
    val examples = modules.filter(_.folder.startsWith("examples/")).map(_.name)

    assert(examples.size > 5)
    assert(published.map(_.name).intersect(examples).isEmpty)
    assert(published.flatMap(_.dependencies).filter(dependency => examples.contains(dependency.module)).isEmpty)
  }

  test("the jars of libktx and the documents tell the tag and the commit that tools/ktx-natives fetches") {
    val script = Files.readString(Path.of("tools/ktx-natives"))
    val made = for (key <- Vector("tag", "commit")) yield s"(?m)^$key=(\\S+)$$".r.findFirstMatchIn(script).get.group(1).nn

    for (file <- Vector("build.sbt", "ktx/README.md")) {
      val text = Files.readString(Path.of(file))
      assert(made.forall(text.contains), file)
    }
    assert(Files.readString(Path.of("ktx/LICENCES.md")).contains(made(1)))
    assert(Files.readString(Path.of("THIRD-PARTY.md")).contains(s"| ${made(0).stripPrefix("v")} |"))
    assert(Files.readString(Path.of("natives/src/main/scala/me/kright/prostor/natives/KtxNatives.scala")).contains(s"\"${made(0).stripPrefix("v")}-"))
  }
}
