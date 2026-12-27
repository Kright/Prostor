package me.kright.prostor.importer

import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.importer.cache.{ImageSeal, ModelSources}
import me.kright.prostor.importer.files.{Ktx2Reader, KtxTexture}
import me.kright.prostor.model.*
import org.scalatest.BeforeAndAfterEach
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.nio.file.attribute.FileTime
import java.nio.file.{Files, Path}
import java.util.concurrent.{Callable, Executor}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.Random

class CacheFilesSuite extends AnyFunSuite with BeforeAndAfterEach {
  private given Arena = Arena.ofAuto()

  private val alone: Executor = _ => ()
  private val dayMs = 24 * 3600 * 1000L
  private var folder = Path.of("")

  override def beforeEach(): Unit = folder = Files.createTempDirectory("prostor-bound")

  override def afterEach(): Unit = TestFolders.delete(folder)

  private def cacheFolder: Path = folder.resolve("cache")

  private def bounded(maxBytes: Long): ModelCache = ModelCache(cacheFolder, maxBytes)

  /** a table with an image of its own */
  private def table(name: String): Path = {
    val source = TestTable.write(folder.resolve(s"sources/$name/table.gltf"))
    val image = source.resolveSibling("table.png")
    val bytes = Files.readAllBytes(image)
    val firstColour = new String(bytes, "ISO-8859-1").indexOf("PLTE") + 4
    Files.write(image, bytes.updated(firstColour, name.hashCode.toByte))
    source
  }

  private def sourceOf(file: Path): ModelSource = ModelSource.whole(file)(files => GltfReader.read(file, files))

  private def load(cache: ModelCache, source: Path): Model = cache.load(sourceOf(source), alone)

  private def models: Vector[Path] = TestFolders.files(cacheFolder.resolve("models"))

  private def images: Vector[Path] = TestFolders.files(cacheFolder.resolve("images"))

  private def makeOlder(file: Path, days: Double): Unit =
    Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis - (days * dayMs).toLong))

  private def bytesOf(files: Vector[Path]): Long = files.filterNot(_.toString.endsWith(".stamps")).map(Files.size(_)).sum

  test("over the bound the files used longest ago go, a model before its images though they may look older, down to a sixteenth under it; under the bound none does") {
    val sources = ArraySeq("a", "b", "c", "d").map(table)
    val parts = sources.zipWithIndex.map { (source, i) =>
      val before = images
      load(bounded(1 << 30), source)
      val own = (model = ModelCache(cacheFolder).file(sourceOf(source)), image = images.diff(before)(0))
      makeOlder(own.model, days = 10 - 2 * i)
      makeOlder(own.image, days = 10 - 2 * i + 0.9)
      own
    }
    val all = bytesOf(models ++ images)
    assert(bounded(all).trim() == null)
    assert(models.size == 8 && images.size == 4)

    assert(bounded(all - 1).trim() == null)
    assert(!Files.exists(parts(0).model) && !Files.exists(ModelSources.stampsOf(parts(0).model)) && models.size == 6)
    assert(bytesOf(models ++ images) <= all - all / 16)

    val twoPairs = parts.drop(2).flatMap(own => ArraySeq(own.model, own.image)).map(Files.size(_)).sum
    bounded(twoPairs * 16 / 15 + 1).trim()
    assert((models ++ images).map(_.toString).toSet == parts.drop(2).flatMap(own => ArraySeq(own.model, ModelSources.stampsOf(own.model), own.image)).map(_.toString).toSet)
  }

  test("what a run has used stays however small the bound is, and that is told once") {
    val sources = ArraySeq("a", "b", "c").map(table)
    sources.foreach(load(bounded(1 << 30), _))
    (models ++ images).foreach(makeOlder(_, days = 30))
    val cache = bounded(1)
    load(cache, sources(1))
    val told = cache.trim()
    assert(told != null && told.contains("this run has used") && told.contains("`maxBytes`"))
    assert(models.map(_.toString).toSet == Set(cache.file(sourceOf(sources(1))), ModelSources.stampsOf(cache.file(sourceOf(sources(1))))).map(_.toString) && images.size == 1)
    load(cache, sources(0))
    assert(cache.trim() == null && models.size == 4 && images.size == 2)
    val notes = load(cache, sources(1)).notes
    assert(!notes.exists(_.contains("made anew")))
  }

  test("the time of use is written when that of before is a day old, and not else") {
    val source = table("a")
    load(bounded(1 << 30), source)
    val files = ArraySeq(ModelCache(cacheFolder).file(sourceOf(source)), images(0))
    for ((days, isWritten) <- ArraySeq((0.9, false), (1.1, true), (400.0, true), (-3.0, true))) {
      files.foreach(makeOlder(_, days))
      val before = files.map(Files.getLastModifiedTime(_).toMillis)
      load(bounded(1 << 30), source)
      val after = files.map(Files.getLastModifiedTime(_).toMillis)
      if (isWritten) assert(after.forall(time => Math.abs(time - System.currentTimeMillis) < 60_000), s"$days days")
      else assert(after == before, s"$days days")
    }
  }

  test("a trim is due when all is quiet for the first time, and then with each sixteenth of the bound") {
    val sources = ArraySeq("a", "b").map(table)
    val cache = bounded(1 << 30)
    load(cache, sources(0))
    assert(!cache.isTrimDue(isQuiet = false) && cache.isTrimDue(isQuiet = true))
    cache.trim()
    assert(!cache.isTrimDue(isQuiet = true))
    load(cache, sources(1))
    assert(!cache.isTrimDue(isQuiet = true))

    val small = bounded(1000)
    load(small, sources(0))
    assert(small.isTrimDue(isQuiet = false))
    small.trim()
    load(small, sources(0))
    assert(!small.isTrimDue(isQuiet = true))
    load(small, sources(1))
    assert(small.isTrimDue(isQuiet = false))
  }

  test("a home or a project given by mistake loses nothing, whatever its files are called") {
    val project = folder.resolve("project")
    val outside = folder.resolve("outside")
    val hash = "0123456789abcdef" * 4
    val uuid = "01234567-89ab-cdef-0123-456789abcdef"
    val ofOthers = TestImages.blocks(16, 16, TexelFormat.Bc7, srgb = true)

    def write(file: Path, bytes: Array[Byte]): Path = {
      Files.createDirectories(file.getParent)
      Files.write(file, bytes)
    }

    // files of a cache of ours, which somebody has put where no cache keeps them
    load(ModelCache(outside), table("a"))
    val ourModel = Files.readAllBytes(TestFolders.files(outside.resolve("models")).find(_.toString.endsWith(".model")).get)
    val ourImage = Files.readAllBytes(TestFolders.files(outside.resolve("images"))(0))
    for (name <- ArraySeq("photo.png", s"$hash.png", s"$hash.ktx2.bak", s"$hash.ktx2", s"${hash.reverse}.ktx2", s"x$hash.ktx2", s"$hash.ktx2.tmp", s"sub/$hash.ktx2")) {
      write(project.resolve(s"images/$name"), Array.fill(100)(7))
    }
    KtxTexture.write(ofOthers, project.resolve(s"images/$hash.ktx2"))
    KtxTexture.write(ofOthers, project.resolve(s"images/${"a" * 64}.ktx2"), Map(ImageSeal.key -> s"$hash 0"))
    write(project.resolve(s"images/${"b" * 64}.ktx2"), ourImage)
    write(project.resolve(s"images/${"c" * 64}.ktx2"), ourImage.take(90))
    write(project.resolve(s"images/${"d" * 64}.ktx2"), new Array[Byte](0))
    for (name <- ArraySeq("car.gltf", "car.model", "car-0123456789abcdef.model", "car-0123456789abcdef.model.stamps", s"car.$uuid.tmp", "deep/car-0123456789abcdef.model")) {
      write(project.resolve(s"models/$name"), Array.fill(100)(7))
    }
    write(project.resolve("models/our.model"), ourModel)
    write(project.resolve("models/deep/our-0123456789abcdef.model"), ourModel)
    write(project.resolve("our-0123456789abcdef.model"), ourModel)
    write(project.resolve(".git/config"), Array.fill(100)(7))
    write(outside.resolve("linked-0123456789abcdef.model"), ourModel)
    Files.createDirectories(project.resolve("models/folder-0123456789abcdef.model"))
    Files.createSymbolicLink(project.resolve("models/linked-0123456789abcdef.model"), outside.resolve("linked-0123456789abcdef.model"))
    Files.createSymbolicLink(project.resolve(s"models/car-0123456789abcdef.model.$uuid.tmp"), outside.resolve("linked-0123456789abcdef.model"))

    def tree: Vector[(String, Long, String)] = ArraySeq(project, outside).flatMap(TestFolders.all).toVector.map { file =>
      (file.toString, Files.getLastModifiedTime(file).toMillis, if (Files.isRegularFile(file)) ModelSources.sha256(FileMemory.read(file)) else "")
    }

    ArraySeq(project, outside).flatMap(TestFolders.all).filter(Files.isRegularFile(_)).foreach(makeOlder(_, days = 1000))
    val before = tree
    assert(before.size > 30)
    ModelCache(project, maxBytes = 1).trim()
    assert(tree == before)

    val source = table("b")
    val cache = ModelCache(project, maxBytes = 1)
    load(cache, source)
    cache.trim()
    val stamps = Files.write(ModelSources.stampsOf(cache.file(sourceOf(source))), Array.fill[Byte](100)(7))
    ModelCache(project, maxBytes = 1).trim()
    assert(!Files.exists(cache.file(sourceOf(source))) && Files.exists(stamps))
    Files.delete(stamps)
    assert(tree.map(_._1) == before.map(_._1) && tree.map(_._3) == before.map(_._3))
  }

  test("a folder that is none or is not there throws nothing") {
    assert(ModelCache(folder.resolve("nothing"), 1).trim() == null && !Files.exists(folder.resolve("nothing")))
    assert(ModelCache(Files.writeString(folder.resolve("a file"), "x"), 1).trim() == null)
  }

  test("a folder that cannot be written throws nothing and loses nothing") {
    load(bounded(1 << 30), table("a"))
    val folders = ArraySeq("models", "images").map(cacheFolder.resolve(_).toFile)
    folders.foreach(_.setWritable(false))
    try {
      if (folders.exists(folder => Files.isWritable(folder.toPath))) cancel("no such folder on Windows")
      assert(bounded(1).trim() == null && models.size == 2 && images.size == 1)
    } finally folders.foreach(_.setWritable(true))
  }

  test("what a program that died left half written goes after a day; an image of an older engine stays until it is used") {
    val source = table("a")
    load(bounded(1 << 30), source)
    val uuid = "01234567-89ab-cdef-0123-456789abcdef"
    val left = ArraySeq(s"${models(0)}.$uuid.tmp", s"${images(0)}.$uuid.tmp").map(Path.of(_))
    for (days <- ArraySeq(0.9, 1.1)) {
      left.foreach(file => makeOlder(Files.write(file, Array[Byte](1)), days))
      bounded(1 << 30).trim()
      assert(left.forall(Files.exists(_)) == days < 1 && models.size + images.size == 3 + (if (days < 1) 2 else 0))
    }

    val image = Ktx2Reader.read("", FileMemory.read(images(0)))
    KtxTexture.write(image, images(0))
    (models ++ images).foreach(makeOlder(_, days = 5))
    bounded(1).trim()
    assert(models.isEmpty && images.size == 1)
    load(bounded(1 << 30), source)
    images.foreach(makeOlder(_, days = 5))
    bounded(1).trim()
    assert(images.isEmpty)
  }

  test("programs that load and trim one folder at once get every model whole") {
    val sources = ArraySeq("a", "b", "c", "d", "e").map(table)
    val expected = sources.map(source => ModelImport.prepare(GltfReader.read(source), alone))
    val jobs = for (i <- 0 until 160) yield (() => {
      val random = Random(i)
      val cache = bounded(if (i % 4 == 0) 1 << 30 else 1 + random.nextInt(5000))
      for (_ <- 0 until 3) {
        val which = random.nextInt(sources.size)
        val model = load(cache, sources(which))
        ModelAssertions.assertSameModel(new Model(model.root), new Model(expected(which).root), s"job $i")
        cache.trim()
      }
    }): Callable[Unit]
    TestExecutors.pool(threads = 8)(_.invokeAll(jobs.asJava).forEach(_.get))
    assert(!(models ++ images).exists(_.toString.endsWith(".tmp")))
  }

  test("a file that another program holds open is deleted beneath it or stays, and that one reads it to its end") {
    val source = table("a")
    load(bounded(1 << 30), source)
    val held = images(0)
    val expected = Files.readAllBytes(held)
    scala.util.Using.resource(Files.newInputStream(held)) { in =>
      bounded(1).trim()
      assert(in.readAllBytes().sameElements(expected))
    }
  }
}
