package me.kright.prostor.editor

import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.importer.{ModelReader, TestBoxes}
import me.kright.prostor.loading.ModelReaders
import me.kright.prostor.model.{Model, ModelException, Node}
import org.scalatest.funsuite.AnyFunSuite

import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN
import java.nio.file.{Files, Path}

/** which files are models, and what each is made of */
class ModelKindsSuite extends AnyFunSuite {
  private val folder = Files.createTempDirectory(Files.createDirectories(Path.of("target", "edited")), "kinds").toAbsolutePath.normalize

  private def kindsOf(own: ModelReader*): ModelKinds = new ModelKinds(new ModelReaders(own*))

  test("the endings are those of the readers; a scene is no model, whoever reads such files") {
    assert(kindsOf().text == ".glb and .gltf" && kindsOf(new TestBoxes().reader).text == ".boxes, .glb and .gltf")
    val kinds = kindsOf(new TestBoxes().reader, new TestBoxes(ending = ".jsonl").reader)
    assert(Seq("a.boxes", "a.GLB", "a.gltf").forall(name => kinds.has(Path.of(name))) && Seq("a.jsonl", "a.png", "boxes").forall(name => !kinds.has(Path.of(name))))
    assert(!kindsOf().has(Path.of("a.boxes")))
    val file = Files.write(folder.resolve("a.boxes"), new Array[Byte](2300))
    assert(kinds.sizeOf(file) == "2.3 kB" && kinds.sizeOf(folder.resolve("none.glb")).isEmpty && kinds.sizeOf(folder.resolve("a.gltf")).isEmpty)
  }

  test("the files of a model are those that its reader asks for, but for one that it can do without; what is wrong in them, or missing, is told with the name of the file") {
    val kinds = kindsOf(new TestBoxes().reader, new ModelReader(version = 1, ".bad")((_, _) => throw new IndexOutOfBoundsException("7 of 3")))
    val file = TestBoxes.write(folder.resolve("yard/yard.boxes"))
    val both = Seq(file, TestBoxes.colorOf(file)).map(_.toString)
    assert(kinds.filesOf(file).map(_.toString) == both)
    Files.writeString(file, "lid 1")
    assert(intercept[ModelException](kinds.filesOf(file)).getMessage.nn.contains("'lid 1' is no box"))
    Files.delete(TestBoxes.colorOf(file))
    assert(Seq(file, TestBoxes.colorOf(file)).forall(path => intercept[ModelException](kinds.filesOf(file)).getMessage.nn.contains(path.getFileName.toString)))
    val bad = Files.writeString(folder.resolve("a.bad"), "")
    assert(Seq(bad.toString, "7 of 3").forall(intercept[ModelException](kinds.filesOf(bad)).getMessage.nn.contains(_)))
    assert(intercept[ModelException](kindsOf().filesOf(file)).getMessage.nn.contains(".glb, .gltf"))
  }

  test("the JSON of glTF tells the same files as the whole reading of it, and a reader of a program in its place is asked") {
    val file = folder.resolve("two.gltf")
    Files.write(folder.resolve("a b.bin"), ByteBuffer.allocate(36).order(LITTLE_ENDIAN).putFloat(4, 1).putFloat(24, 1).array)
    Files.write(folder.resolve("c.bin"), Array[Byte](0, 0, 1, 0, 2, 0))
    Files.writeString(file, """{"asset":{"version":"2.0"},"buffers":[{"uri":"a%20b.bin","byteLength":36},{"uri":"c.bin","byteLength":6}],
      |"bufferViews":[{"buffer":0,"byteLength":36},{"buffer":1,"byteLength":6}],
      |"accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]},{"bufferView":1,"componentType":5123,"count":3,"type":"SCALAR"}],
      |"meshes":[{"primitives":[{"attributes":{"POSITION":0},"indices":1}]}],"nodes":[{"name":"sail","mesh":0}],"scenes":[{"nodes":[0]}],"scene":0}""".stripMargin)
    val whole = kindsOf(new ModelReader(version = 1, ".gltf")((file, files) => GltfReader.read(file, files)))
    val names = kindsOf().filesOf(file).map(_.getFileName.toString)
    assert(names == Seq("two.gltf", "a b.bin", "c.bin") && names == whole.filesOf(file).map(_.getFileName.toString))
    val other = kindsOf(new ModelReader(version = 1, ".gltf")((file, files) => { files.needs(file.resolveSibling("c.bin")); files.needs(file.resolveSibling("none.txt")); Model(Node("own")) }))
    assert(other.filesOf(file).map(_.getFileName.toString) == Seq("two.gltf", "c.bin"))
  }
}
