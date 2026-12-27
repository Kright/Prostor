package me.kright.prostor.gltf

import me.kright.prostor.model.{MaterialState, Model}

import java.lang.foreign.Arena
import java.nio.file.{Files, Path}

class ReadmeSuite extends GltfSuite {
  def loadTree(file: Path)(using Arena): Model = {
    val model = GltfReader.read(file)
    model.notes.foreach(println)
    model.withMaterials(m => if (m.name.contains("leaves")) m.copy(state = MaterialState.CutOut(0.5)) else m)
  }

  test("the example runs") {
    val builder = GltfBuilder()
    builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 0, 1, 0, 0, 0, 1, 0))
    val file = write("tree.glb", builder.glb(""""nodes":[{"mesh":0,"name":"crown"}],"materials":[{"name":"leaves","alphaMode":"BLEND"}],""" +
      """"meshes":[{"primitives":[{"material":0,"attributes":{"POSITION":0}}]}]"""))
    val model = loadTree(file)
    assert(model.node("crown").parts(0).material.state == MaterialState.CutOut(0.5))
  }

  test("the example that runs is the one of the README") {
    val listing = """(?s)```scala\n(.*?)\n```""".r.findFirstMatchIn(Files.readString(Path.of("README.md"))).get.group(1).nn
    val source = Files.readString(Path.of("src/test/scala/me/kright/prostor/gltf/ReadmeSuite.scala"))
    assert(plain(source).contains(plain(listing)))
  }

  /** without indents and comments */
  private def plain(text: String): String =
    text.linesIterator.map(_.replaceFirst(" +// .*", "").nn.trim).mkString("\n")
}
