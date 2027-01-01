package me.kright.prostor

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}

/** What goes to a public repository stays there for good, so it goes by a list. */
class PublishedModulesSuite extends AnyFunSuite {
  private val modules = BuildModules.of(Files.readString(Path.of("build.sbt")))
  private val published = modules.filter(module => module.isPublished)

  test("only the modules named here are published") {
    val named = Vector("acoustics", "acousticsLinux", "acousticsWindows", "engine", "glfw", "glsl", "gltf", "imgui", "importer", "inspector", "ktxLinux", "ktxWindows", "light", "loading", "model", "monitors", "natives", "nature", "osm", "raytracing",
      "region", "remote", "scene", "scenefile", "scenery", "sky", "smoke", "sound", "stars", "text", "tone", "tracks", "view", "voices", "vulkan")

    assert(published.map(_.name).sorted == named)
  }

  test("what is sent out is sent by `publish` or `publishSigned`, which both ask for `publish / skip`; the other two that a module may allow stay on the computer") {
    val sent = """sbt --batch (\w+)""".r.findAllMatchIn(Files.readString(Path.of(".github/workflows/publish.yml"))).map(_.group(1).nn).toSet
    val allowed = """(\w+) / skip := false""".r.findAllMatchIn(Files.readString(Path.of("build.sbt"))).map(_.group(1).nn).toSet

    assert(sent == Set("publishLocal", "publish", "publishSigned", "sonaUpload"))
    assert(allowed == Set("publishLocal", "publishM2"))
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
