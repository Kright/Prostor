package me.kright.prostor

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}

/** What goes to a public repository stays there for good, so it goes by a list. */
class PublishedModulesSuite extends AnyFunSuite {
  private val modules = BuildModules.of(Files.readString(Path.of("build.sbt")))
  private val published = modules.filter(module => module.isPublished)

  test("only the modules named here are published") {
    val named = Vector("acoustics", "acousticsLinux", "acousticsWindows", "engine", "glfw", "glsl", "gltf", "imgui", "importer", "inspector", "ktxLinux", "ktxWindows", "light", "loading", "model", "monitors", "natives", "nature", "raytracing",
      "remote", "scene", "scenefile", "sky", "smoke", "sound", "stars", "text", "tone", "tracks", "view", "voices", "vulkan")

    assert(published.map(_.name).sorted == named)
  }

  test("nothing in `examples` is published, and nothing that is published stands on it") {
    val examples = modules.filter(_.folder.startsWith("examples/")).map(_.name)

    assert(examples.size > 5)
    assert(published.map(_.name).intersect(examples).isEmpty)
    assert(published.flatMap(_.dependencies).filter(dependency => examples.contains(dependency.module)).isEmpty)
  }

  for ((library, tool, readme, licences, code) <- Seq(
    ("libktx", "tools/ktx-natives", "ktx/README.md", "ktx/LICENCES.md", "natives/src/main/scala/me/kright/prostor/natives/KtxNatives.scala"),
    ("Steam Audio", "tools/acoustics-natives", "acoustics/NATIVES.md", "acoustics/LICENCES.md", "acoustics/src/main/scala/me/kright/prostor/acoustics/PhononLibrary.scala"),
  )) test(s"the jars of $library and the documents tell the tag and the commit that $tool fetches") {
    val script = Files.readString(Path.of(tool))
    val made = for (key <- Vector("tag", "commit")) yield s"(?m)^$key=(\\S+)$$".r.findFirstMatchIn(script).get.group(1).nn

    for (file <- Vector("build.sbt", readme)) {
      val text = Files.readString(Path.of(file))
      assert(made.forall(text.contains), file)
    }
    assert(Files.readString(Path.of(licences)).contains(made(1)))
    assert(Files.readString(Path.of("THIRD-PARTY.md")).contains(s"| ${made(0).stripPrefix("v")} |"))
    assert(Files.readString(Path.of(code)).contains(s"\"${made(0).stripPrefix("v")}-"))
  }
}
