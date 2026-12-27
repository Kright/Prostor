package me.kright.prostor.loading

import me.kright.prostor.importer.{ModelCache, ModelReader, TestBoxes}
import me.kright.prostor.model.{Model, ModelException, ModelFiles}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.nio.file.Path

class ModelReadersSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private def reader(endings: String*): ModelReader = new ModelReader(version = 1, endings *)((_, _) => throw new AssertionError)

  test("a file is read by the ending of its name, of any case, the longest that fits, and glTF without a word") {
    val (boxes, yard, both) = (reader(".Boxes"), reader(".yard.boxes"), reader(".a", ".b"))
    val readers = new ModelReaders(boxes, yard, both)
    for ((name, expected) <- Vector("car.boxes" -> boxes, "CAR.BOXES" -> boxes, "car.yard.boxes" -> yard, "car.a" -> both, "car.b" -> both, "car.gltf" -> ModelReaders.gltf, "car.GLB" -> ModelReaders.gltf)) {
      assert(readers.readerOf(Path.of("somewhere", name)) eq expected, name)
    }
    assert(readers.endings == Vector(".a", ".b", ".boxes", ".glb", ".gltf", ".yard.boxes"))
  }

  test("a reader of the program takes the place of that of glTF for its ending alone, and its prepared models that of others") {
    val own = reader(".glb")
    val (readers, usual) = (new ModelReaders(own), new ModelReaders())
    val (binary, text) = (Path.of("car.glb"), Path.of("car.gltf"))
    assert((readers.readerOf(binary) eq own) && (readers.readerOf(text) eq ModelReaders.gltf))
    assert(readers.source(binary) != usual.source(binary) && readers.source(text) == usual.source(text))
    val cache = new ModelCache(Path.of("cache"))
    assert(cache.file(readers.source(binary)).equals(cache.file(usual.source(binary))))
  }

  test("two readers of the program for one ending, one without a version and an ending without a dot are refused") {
    assert(intercept[IllegalArgumentException](new ModelReaders(reader(".boxes"), reader(".a", ".BOXES"))).getMessage.contains("'.boxes'"))
    assert(intercept[IllegalArgumentException](new ModelReaders(new ModelReader(version = 0, ".boxes")((_, _) => throw new AssertionError))).getMessage.contains("begin with 1"))
    intercept[IllegalArgumentException](reader("boxes"))
    intercept[IllegalArgumentException](reader())
    new ModelReaders(reader(".boxes", ".BOXES"))
  }

  test("a file that nobody reads is named by what reads it, with the endings there are") {
    val readers = new ModelReaders(new TestBoxes().reader)
    for (name <- Vector("car.fbx", "car", "glb")) {
      val file = Path.of("props", name)
      val said = intercept[ModelException](readers.source(file).read(new ModelFiles): Model).getMessage.nn
      assert(readers.readerOf(file) == null && said.contains(file.toString) && said.contains(".boxes, .glb, .gltf"))
    }
  }
}
