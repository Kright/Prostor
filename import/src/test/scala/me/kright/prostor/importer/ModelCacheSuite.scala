package me.kright.prostor.importer

import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.model.*
import org.scalatest.BeforeAndAfterEach
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, MemorySegment}
import java.nio.file.attribute.FileTime
import java.nio.file.{Files, Path}
import java.security.MessageDigest
import java.util.HexFormat
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.{Callable, CountDownLatch, ExecutionException, Executor, FutureTask}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*

class ModelCacheSuite extends AnyFunSuite with BeforeAndAfterEach {
  private given Arena = Arena.ofAuto()

  private val alone: Executor = _ => ()
  private var folder = Path.of("")
  private var reads = 0

  override def beforeEach(): Unit = {
    folder = Files.createTempDirectory("prostor-models")
    reads = 0
  }

  override def afterEach(): Unit = TestFolders.delete(folder)

  private def cache: ModelCache = ModelCache(folder.resolve("cache"))

  private def load(source: Path, cache: ModelCache = cache, compress: Boolean = true, meshlets: Boolean = false): Model =
    cache.load(counted(source), alone, ImportSettings(compress, meshlets))

  private def counted(source: Path): ModelSource = ModelSource.whole(source) { files =>
    reads += 1
    GltfReader.read(source, files)
  }

  /** a `.gltf` with its buffer and its image in files of their own */
  private def table(name: String = "assets/table.gltf"): Path = TestTable.write(folder.resolve(name))

  /** a file that was changed just now is hashed each time */
  private def waitTillOld(): Unit = Thread.sleep(2100)

  private def quietly(model: Model): Model = new Model(model.root, ArraySeq.empty)

  test("the second load reads neither the source nor the images of it, and gives the same") {
    val source = table()
    waitTillOld()
    val expected = ModelImport.prepare(GltfReader.read(source), alone)
    for (compress <- Vector(true, false)) {
      val first = load(source, compress = compress)
      reads = 0
      val second = load(source, compress = compress)
      assert(reads == 0)
      ModelAssertions.assertSameModel(second, first, s"compress = $compress")
      ModelAssertions.assertSameTree(second.root, first.root)
      if (compress) ModelAssertions.assertSameModel(second, expected, "without a cache")
    }
    assert(TestFolders.files(folder.resolve("cache/models")).size == 4)
  }

  test("with meshlets and without a model lies in two files of one folder, and neither is given for the other") {
    val source = table()
    waitTillOld()
    val whole = load(source)
    val wholeFile = Files.readAllBytes(cache.file(counted(source)))
    val cut = load(source, meshlets = true)
    assert(reads == 2 && Files.readAllBytes(cache.file(counted(source))).sameElements(wholeFile))
    def isCut(model: Model): Boolean = ModelAssertions.parts(model).forall(_.mesh.meshlets != null)
    assert(isCut(cut) && ModelAssertions.parts(whole).forall(_.mesh.meshlets == null))

    ModelAssertions.assertSameModel(load(source), whole, "without")
    ModelAssertions.assertSameModel(load(source, meshlets = true), cut, "with")
    for (meshlets <- Vector(false, true)) {
      cache.prepare(counted(source), alone, ImportSettings(meshlets = meshlets))
      val packed = cache.open(counted(source), alone, ImportSettings(meshlets = meshlets))
      assert(packed.file.equals(cache.file(counted(source), ImportSettings(meshlets = meshlets))) && isCut(packed.read(cache.images, alone)) == meshlets)
    }
    assert(reads == 2)

    val (here, there) = (cache.file(counted(source)), cache.file(counted(source), ImportSettings(meshlets = true)))
    val cutFile = Files.readAllBytes(there)
    Files.write(here, cutFile)
    Files.write(there, wholeFile)
    ModelAssertions.assertSameModel(load(source), whole, "without, where the other file lay")
    ModelAssertions.assertSameModel(load(source, meshlets = true), cut, "with, where the other file lay")
    assert(reads == 4 && Files.readAllBytes(here).sameElements(wholeFile) && Files.readAllBytes(there).sameElements(cutFile))
  }

  test("a model that several ask for at once is prepared once; who waits for it may be interrupted") {
    val source = table()
    val shared = cache
    val (begun, isToRead) = (new CountDownLatch(1), new CountDownLatch(1))
    val readCount = new AtomicInteger()
    val slow = ModelSource.whole(source) { files =>
      readCount.incrementAndGet()
      begun.countDown()
      isToRead.await()
      GltfReader.read(source, files)
    }
    val asked = ArraySeq.fill(3)(new FutureTask(() => shared.load(slow, alone)))
    val threads = asked.map(new Thread(_))
    try {
      threads(0).start()
      begun.await()
      threads.drop(1).foreach(_.start())
      while (!threads.forall(_.getState.eq(Thread.State.WAITING))) Thread.sleep(1)
      threads(2).interrupt()
      assert(intercept[ExecutionException](asked(2).get).getCause.isInstanceOf[InterruptedException])
    } finally isToRead.countDown()
    ModelAssertions.assertSameModel(asked(1).get, asked(0).get, "found by the one that waited")
    assert(readCount.get == 1)
  }

  test("an unpacked size over the limit is refused with what to do, and a larger limit finds what was made") {
    val source = table()
    def told(tight: Long): String = intercept[ModelException](cache.load(counted(source), alone, ImportSettings(maxImageBytes = tight))).problem
    assert(told(tight = 1).contains("the limit is 1: `maxImageBytes` of ImportSettings, and of ProstorApp"))
    cache.prepare(counted(source), alone, ImportSettings(maxImageBytes = 1L << 33))
    reads = 0
    cache.load(counted(source), alone)
    assert(reads == 0)
  }

  test("a change of any file of the source is noticed, of the same length and with its times set back too") {
    val source = table()
    waitTillOld()
    load(source)
    for (name <- Vector("table.gltf", "table.bin", "table.png")) {
      val file = source.resolveSibling(name)
      val time = Files.getLastModifiedTime(file)
      TestTable.change(file)
      // Windows does not tell of such a change
      if (file.getFileSystem.supportedFileAttributeViews.contains("unix")) Files.setLastModifiedTime(file, time)
      reads = 0
      val changed = load(source)
      assert(reads == 1, name)
      ModelAssertions.assertSameModel(changed, ModelImport.prepare(GltfReader.read(source), alone), name)
      load(source)
      assert(reads == 1, name)
    }
    assert(TestFolders.files(folder.resolve("cache/models")).size == 2, "the edited model has taken the place of the one before")
  }

  test("a file that was touched, or copied with the same bytes, is hashed once and not read again") {
    val source = table()
    load(source)
    waitTillOld()
    reads = 0
    val stamps = TestFolders.files(folder.resolve("cache/models")).find(_.toString.endsWith(".stamps")).get
    load(source)
    val hashed = Files.readAllBytes(stamps)
    Files.setLastModifiedTime(source, FileTime.fromMillis(1_000_000_000_000L))
    load(source)
    waitTillOld()
    load(source)
    assert(reads == 0)
    assert(!Files.readAllBytes(stamps).sameElements(hashed))
    for (spoil <- Vector[() => Any](() => Files.delete(stamps), () => Files.write(stamps, hashed.take(40)), () => Files.write(stamps, hashed.updated(50, 1.toByte)))) {
      spoil()
      load(source)
      assert(reads == 0)
    }
  }

  test("a source that is gone is told by its reader, though the prepared model is there") {
    val source = table()
    load(source)
    Files.delete(source.resolveSibling("table.bin"))
    assert(intercept[ModelException](load(source)).getMessage.nn.contains("there is no file"))
    Files.delete(source)
    assert(intercept[ModelException](load(source)).getMessage.nn.contains("there is no file"))
  }

  test("a prepared file that is cut, spoilt or foreign, or an image that is, costs a note, and the next load finds all whole") {
    val source = table()
    val expected = load(source)
    val file = cache.file(counted(source))
    val whole = Files.readAllBytes(file)
    val image = TestFolders.files(folder.resolve("cache/images"))(0)
    val wholeImage = Files.readAllBytes(image)
    for ((name, spoil) <- Vector[(String, () => Any)](
      "cut" -> (() => Files.write(file, whole.take(whole.length / 2))),
      "empty" -> (() => Files.write(file, new Array[Byte](0))),
      "one bit" -> (() => Files.write(file, whole.updated(whole.length - 9, (whole(whole.length - 9) ^ 1).toByte))),
      "a folder's worth of nothing" -> (() => Files.writeString(file, "this is no model of ours, not even a little")),
      "an image is gone" -> (() => Files.delete(image)),
      "an image is cut" -> (() => Files.write(image, wholeImage.take(wholeImage.length - 1))),
      "a texel is spoilt" -> (() => Files.write(image, wholeImage.updated(wholeImage.length - 3, (wholeImage(wholeImage.length - 3) ^ 1).toByte))))) {
      spoil()
      val again = load(source)
      ModelAssertions.assertSameModel(quietly(again), quietly(expected), name)
      assert(again.notes.size == expected.notes.size + 1 && again.notes.last.contains("could not be used and is made anew"), name)
      ModelAssertions.assertSameModel(load(source), expected, name)
    }
  }

  test("an image that comes with blocks is kept too, and made whole if it is spoilt") {
    val source = table()
    val blocks = TestImages.blocks(64, 64, TexelFormat.Bc7, srgb = true)
    val square = MeshShapes.terrain(cells = 2, minX = 0, minZ = 0, side = 1, MeshShapes.noisy)

    val wall = ModelSource.whole(source) { files =>
      reads += 1
      files.opened(source, summon[Arena].allocate(1))
      Model(square, Material("wall", baseColorMap = Texture(blocks, Wrap.Repeat, Wrap.Repeat, smooth = true)))
    }

    def loaded(): Model = cache.load(wall, alone)

    def assertBlocks(model: Model): Unit =
      ModelAssertions.assertSameImage(ModelAssertions.imageOf(model.root.parts(0).material.baseColorMap), blocks, "blocks")

    Files.write(source, Array[Byte](0))
    assertBlocks(loaded())
    val image = TestFolders.files(folder.resolve("cache/images"))(0)
    val whole = Files.readAllBytes(image)
    Files.write(image, whole.updated(whole.length - 1, (whole.last ^ 1).toByte))
    assertBlocks(loaded())
    assert(reads == 2 && Files.readAllBytes(image).sameElements(whole))
    assertBlocks(loaded())
    assert(reads == 2)
  }

  test("a file of another version is passed over without a word, and one that belongs to another source or other settings") {
    val source = table()
    val expected = load(source)
    val file = cache.file(counted(source))
    val whole = Files.readAllBytes(file)
    Files.write(file, whole.updated(9, (whole(9) + 1).toByte))
    ModelAssertions.assertSameModel(load(source), expected, "another version")
    val other = table("others/table.gltf")
    TestTable.change(other.resolveSibling("table.bin"))
    load(other)
    Files.write(file, Files.readAllBytes(cache.file(counted(other))))
    ModelAssertions.assertSameModel(load(source), expected, "another source")
    load(source, compress = false)
    Files.write(file, Files.readAllBytes(cache.file(counted(source), ImportSettings(compress = false))))
    ModelAssertions.assertSameModel(load(source), expected, "other settings")
  }

  test("a folder that moves with its sources is still good, and so is one that nobody can write") {
    val source = table("game/models/table.gltf")
    val shipped = folder.resolve("game/cache")
    ModelCache(shipped).prepare(counted(source), alone)
    ModelCache(shipped).prepare(counted(source), alone)
    assert(reads == 1)
    Files.move(folder.resolve("game"), folder.resolve("installed"))
    TestFolders.files(folder.resolve("installed/cache")).filter(_.toString.endsWith(".stamps")).foreach(Files.delete(_))
    val models = folder.resolve("installed/cache/models")
    models.toFile.setWritable(false)
    try {
      load(folder.resolve("installed/models/table.gltf"), ModelCache(folder.resolve("installed/cache")))
      assert(reads == 1)
    } finally models.toFile.setWritable(true)
  }

  test("a cache that cannot be written costs a note to a program and stops a tool") {
    val source = table()
    val notFolder = ModelCache(Files.writeString(folder.resolve("a file"), ""))
    assert(load(source, notFolder).notes.last.contains("the prepared model is not in the cache"))
    intercept[java.io.IOException](notFolder.prepare(counted(source), alone))
  }

  test("a reader that tells of no file has its models made each time, with a note, and stops a tool") {
    val source = table()
    val silent = ModelSource.whole(source)(_ => GltfReader.read(source))
    for (_ <- 0 until 2) assert(cache.load(silent, alone).notes.last.contains("did not open"))
    assert(intercept[IllegalArgumentException](cache.prepare(silent, alone)).getMessage.contains("did not open"))
    assert(!Files.exists(cache.file(counted(source))))
  }

  test("a source with the longest name a file may have is kept too") {
    val source = table()
    val long = Files.move(source, source.resolveSibling("t" * 250 + ".gltf"))
    waitTillOld()
    load(long)
    load(long)
    assert(reads == 1)
  }

  test("many load one model at once, while its file is spoilt now and then: each gets it whole, and nothing else is left") {
    val source = table()
    waitTillOld()
    val expected = quietly(load(source))
    val file = cache.file(counted(source))
    val jobs = for (i <- 0 until 120) yield (() => {
      if (i % 10 == 9) Files.write(file, Array[Byte](1, 2, 3))
      ModelAssertions.assertSameModel(quietly(ModelCache(folder.resolve("cache")).load(ModelSource.whole(source)(files => GltfReader.read(source, files)), alone)), expected, s"load $i")
    }): Callable[Unit]
    TestExecutors.pool(threads = 8)(_.invokeAll(jobs.asJava).forEach(_.get))
    assert(TestFolders.files(folder.resolve("cache/models")).size == 2)
  }

  private val threeModels = Vector("BoxVertexColors.glb", "MetalRoughSpheresNoTextures.glb", "SimpleInstancing.glb")

  private def readOne(name: String): Model = GltfReader.read(Path.of("../gltf/src/test/resources/khronos").resolve(name))

  test("a change of what is prepared from the same files raises the version") {
    val digest = MessageDigest.getInstance("SHA-256")
    for (name <- threeModels) {
      val model = ModelImport.prepare(readOne(name), alone)
      val file = folder.resolve(name)
      PackedModel.write(file, model, key = "", ArraySeq.empty, cache.images)
      digest.update(Files.readAllBytes(file).drop(16))
    }
    assert((PackedModel.version, HexFormat.of.formatHex(digest.digest).take(16)) == (9, "1d1d06a1fdd33c46"),
      "the meshes, materials or nodes are others: raise PackedModel.version, or old caches give the old ones, and write both here")
  }

  test("a change of the pieces raises the version of what cuts them") {
    val digest = MessageDigest.getInstance("SHA-256")
    for (name <- threeModels; mesh <- ModelAssertions.parts(readOne(name)).map(_.mesh).distinct) {
      val cut = VertexOrder.order(VertexMerger.merge(mesh), MeshletLimits.standard)
      for (stream <- Vector(cut.indices.memory, cut.meshlets.nn.pieces.memory)) digest.update(stream.asByteBuffer)
    }
    assert((MeshletCutter.version, HexFormat.of.formatHex(digest.digest).take(16)) == (2, "6d1fa8e9e26d9315"),
      "the pieces are others: raise MeshletCutter.version, or old caches give the old ones, and write both here. If nothing was changed, look at the processor and the system: " +
        "the places are floats of the files and nothing is simplified, but another build of meshoptimizer may round in another way")
  }

  test("a file of a model that is not cut has the layout and the name it had before there were meshlets") {
    assert(PackedModel.print(isCut = false) == "d5eb8786eb8e623d")
    assert(ModelCache(Path.of("/cache")).file(ModelSource.whole(Path.of("/models/car.glb"))(_ => fail("it is not read"))).equals(Path.of("/cache/models/car.glb-fb5af8a100702f4b.model")))
  }
}
