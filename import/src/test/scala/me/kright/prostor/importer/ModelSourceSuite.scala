package me.kright.prostor.importer

import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.model.*
import org.scalatest.BeforeAndAfterEach
import org.scalatest.funsuite.AnyFunSuite

import java.io.IOException
import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.{Callable, Executor}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*

/** models that a program reads or makes by itself, out of a cache */
class ModelSourceSuite extends AnyFunSuite with BeforeAndAfterEach {
  private given Arena = Arena.ofAuto()

  private val alone: Executor = _ => ()
  private var folder = Path.of("")

  override def beforeEach(): Unit = folder = Files.createTempDirectory("prostor-sources")

  override def afterEach(): Unit = TestFolders.delete(folder)

  private def cache: ModelCache = ModelCache(folder.resolve("cache"))

  private def shelf(): TestShelf = TestShelf.write(folder.resolve("assets/car.shelf"), "body" -> 2, "wheel" -> 0.5)

  private def models: Vector[Path] = TestFolders.files(folder.resolve("cache/models")).filter(_.toString.endsWith(".model"))

  private def made(name: String, side: Double): Model = ModelImport.prepare(TestShelf.model(name, side), alone)

  private def quietly(model: Model): Model = new Model(model.root, ArraySeq.empty)

  private def spoil(file: Path): Unit = {
    val bytes = Files.readAllBytes(file)
    Files.write(file, bytes.updated(bytes.length - 3, (bytes(bytes.length - 3) ^ 1).toByte))
  }

  test("several models of one file are read once each, and found again with their slots, each its own") {
    val car = shelf()
    for (_ <- 0 until 3; (key, side) <- Vector("body" -> 2.0, "wheel" -> 0.5)) {
      ModelAssertions.assertSameModel(cache.load(car.source(key), alone), made(key, side), key)
    }
    assert(car.reads.get == 2 && models.size == 2)
  }

  test("their common images are files of the cache once, and their common mesh is whole in both") {
    val car = shelf()
    val body = cache.load(car.source("body"), alone)
    val images = TestFolders.files(folder.resolve("cache/images")).map(_.toString)
    val wheel = cache.load(car.source("wheel"), alone)
    assert(TestFolders.files(folder.resolve("cache/images")).map(_.toString) == images)
    val contents = Vector(body, wheel).map(model => ModelAssertions.imageOf(model.root.parts(0).material.baseColorMap).content.nn)
    assert(contents.distinct.size == 1)
    assert(body.root.parts(1).mesh.name == "foot" && wheel.root.parts(1).mesh.name == "foot")
  }

  test("another version of the reader is read anew and takes the place of the one before") {
    val car = shelf()
    for ((version, reads) <- Vector(1 -> 1, 2 -> 2, 2 -> 2, 1 -> 3)) {
      ModelAssertions.assertSameModel(cache.load(car.source("body", version), alone), made("body", 2.0 * version), s"version $version")
      assert(car.reads.get == reads && models.size == 1)
    }
  }

  test("a file that has changed is read anew for each of its models") {
    val car = shelf()
    for (key <- Vector("body", "wheel")) cache.load(car.source(key), alone)
    TestShelf.write(car.file, "body" -> 3, "wheel" -> 0.7)
    for (_ <- 0 until 2; (key, side) <- Vector("body" -> 3.0, "wheel" -> 0.7)) ModelAssertions.assertSameModel(cache.load(car.source(key), alone), made(key, side), key)
    assert(car.reads.get == 4 && models.size == 2)
  }

  test("a spoilt model costs a note and one more reading, and the others of its file nothing") {
    val car = shelf()
    for (key <- Vector("body", "wheel")) cache.load(car.source(key), alone)
    spoil(cache.file(car.source("body")))
    val again = cache.load(car.source("body"), alone)
    assert(again.notes.last.contains("is made anew"))
    ModelAssertions.assertSameModel(quietly(again), made("body", 2), "made anew")
    for (key <- Vector("body", "wheel")) assert(cache.load(car.source(key), alone).notes.isEmpty)
    assert(car.reads.get == 3)
  }

  test("a reader that opens its file in a way of its own, or tells of others alone, is not believed: a note to a program, an error to a tool") {
    val car = shelf()
    val beside = Files.writeString(folder.resolve("assets/colours"), "red")
    for ((name, told) <- Vector("nothing" -> ArraySeq.empty[Path], "others" -> ArraySeq(beside))) {
      val silent = ModelSource(name, version = 1, car.file) { files =>
        car.reads.incrementAndGet()
        told.foreach(files.read(_))
        TestShelf.model("body", 2)
      }
      val before = car.reads.get
      for (_ <- 0 until 2) assert(cache.load(silent, alone).notes.last.contains(s"the reader of ${car.file}, '$name' did not open"))
      assert(car.reads.get == before + 2 && models.isEmpty)
      assert(intercept[IllegalArgumentException](cache.prepare(silent, alone)).getMessage.contains("did not open"))
    }
  }

  test("a model of no file is known by its key and its version alone, and by the files it opens") {
    var count = 0
    val seeds = Files.writeString(folder.resolve("seeds"), "3")

    def ring(version: Int, tells: Boolean = false): ModelSource = ModelSource("game/ring", version) { files =>
      count += 1
      if (tells) files.read(seeds)
      TestShelf.model("ring", version)
    }

    for ((version, makings) <- Vector(1 -> 1, 1 -> 1, 2 -> 2, 2 -> 2)) {
      ModelAssertions.assertSameModel(cache.load(ring(version), alone), made("ring", version), s"version $version")
      assert(count == makings && models.size == 1)
    }
    for (_ <- 0 until 2) cache.load(ring(version = 3, tells = true), alone)
    assert(count == 3)
    Files.writeString(seeds, "4")
    for (_ <- 0 until 2) cache.load(ring(version = 3, tells = true), alone)
    assert(count == 4)
  }

  test("keys that would make one name of a file, the same key of another file or of none, and the file as the engine reads it are models of their own") {
    val table = TestTable.write(folder.resolve("assets/table.gltf"))
    val other = TestTable.write(folder.resolve("others/table.gltf"))
    val long = "k" * 300
    val sources = Vector(ModelSource("a/b", 1, table)(_ => throw new AssertionError), ModelSource("a_b", 1, table)(_ => throw new AssertionError), ModelSource(long, 1, table)(_ => throw new AssertionError),
      ModelSource("a/b", 1, other)(_ => throw new AssertionError), ModelSource("a/b", 1)(_ => throw new AssertionError), ModelSource.whole(table)(_ => throw new AssertionError))
    val files = sources.map(cache.file(_))
    assert(files.map(_.toString).distinct.size == sources.size && files.forall(file => file.getParent.equals(folder.resolve("cache/models")) && file.getFileName.toString.length < 200))
    assert(sources.distinct.size == sources.size)
    intercept[IllegalArgumentException](ModelSource("", 1, table)(_ => throw new AssertionError))
  }

  test("what a tool has prepared is found by a program, whole or as a file to be read in parts") {
    val car = shelf()
    cache.prepare(car.source("body"), alone)
    cache.prepare(car.source("body"), alone)
    ModelAssertions.assertSameModel(cache.load(car.source("body"), alone), made("body", 2), "loaded")
    ModelAssertions.assertSameModel(cache.open(car.source("body"), alone).read(cache.images, alone), made("body", 2), "opened")
    assert(car.reads.get == 1)
    cache.open(car.source("body", version = 2), alone)
    assert(car.reads.get == 2)
  }

  test("what another program has put in the place of a model stays, whether this one finds its own spoilt or has made it a second time") {
    val car = shelf()
    val before = cache.open(car.source("body", version = 1), alone)
    val after = cache.open(car.source("body", version = 2), alone)
    intercept[IllegalArgumentException](before.read(cache.images, alone))
    cache.discard(before)
    ModelAssertions.assertSameModel(after.read(cache.images, alone), made("body", 4), "after a discard")

    val asked = AtomicInteger()
    def box: ModelSource = ModelSource("test/box", version = 1) { _ =>
      val side = asked.incrementAndGet()
      if (side == 1) cache.open(box, alone)
      TestShelf.model("box", side)
    }
    ModelAssertions.assertSameModel(cache.open(box, alone).read(cache.images, alone), made("box", 2), "made meanwhile")
    assert(asked.get == 2)
  }

  test("programs of two versions side by side in one folder open each its own") {
    val car = shelf()
    val jobs = for (version <- Vector(1, 2)) yield (() => {
      val own = cache
      for (_ <- 0 until 100) {
        val packed = own.open(car.source("body", version), alone)
        assert(packed.head.key.endsWith(s"version $version"))
        try packed.read(own.images, alone) catch { case _: (IOException | RuntimeException) => own.discard(packed) }
      }
    }): Callable[Unit]
    TestExecutors.pool(threads = 2)(_.invokeAll(jobs.asJava).forEach(_.get))
  }

  test("the models of a file that are asked for at once, each by several threads, come whole") {
    val car = shelf()
    val expected = Map("body" -> made("body", 2), "wheel" -> made("wheel", 0.5))
    val jobs = for (i <- 0 until 64; key = if (i % 2 == 0) "body" else "wheel") yield (() => {
      ModelAssertions.assertSameModel(quietly(cache.load(car.source(key), alone)), expected(key), s"load $i")
    }): Callable[Unit]
    TestExecutors.pool(threads = 8)(_.invokeAll(jobs.asJava).forEach(_.get))
    assert(models.size == 2)
  }

  test("a model of glTF that was prepared before there were keys is still found") {
    val table = TestTable.write(folder.resolve("assets/table.gltf"))
    val source = ModelSource.whole(table)(files => GltfReader.read(table, files))
    cache.prepare(source, alone)
    val packed = PackedModel.open(cache.file(source)).nn
    assert(packed.head.key == s"../assets/table.gltf, blocks, images ${ImageCache.version}")
    val print = me.kright.prostor.importer.cache.ModelSources.sha256(java.lang.foreign.MemorySegment.ofArray(s"${PackedModel.print(isCut = false)} ${packed.head.key}".getBytes("UTF-8")))
    assert(cache.file(source).getFileName.toString == s"table.gltf-${print.take(16)}.model")
  }
}
