package me.kright.prostor.importer

import me.kright.prostor.importer.cache.ImageSeal
import me.kright.prostor.importer.files.{Ktx2Reader, KtxTexture}
import me.kright.prostor.model.*
import org.scalatest.BeforeAndAfterEach
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.nio.file.{Files, Path, StandardCopyOption}
import java.security.MessageDigest
import java.util.HexFormat
import java.util.concurrent.{Callable, Executor}
import scala.jdk.CollectionConverters.*
import scala.jdk.StreamConverters.*
import scala.util.Using

class ImageCacheSuite extends AnyFunSuite with BeforeAndAfterEach {
  private given CanEqual[Path, Path] = CanEqual.derived
  private given Arena = Arena.ofAuto()

  private val alone: Executor = _ => ()
  private var folder: Path = Path.of("")

  override def beforeEach(): Unit = folder = Files.createTempDirectory("prostor-cache")

  override def afterEach(): Unit = {
    files().foreach(Files.delete(_))
    Files.delete(folder)
  }

  private def files(): Vector[Path] = Using.resource(Files.list(folder))(_.toScala(Vector))

  private def timesOfFiles(): Map[Path, Long] = files().map(file => file -> Files.getLastModifiedTime(file).toMillis).toMap

  test("the second run gives what the first one gave, out of the same files") {
    val model = TestModels.varied
    val expected = ModelImport.prepare(model, alone)
    for (compress <- Vector(true, false)) {
      val first = ModelImport.prepare(model, alone, ImportSettings(compress), ImageCache(folder))
      val made = timesOfFiles()
      assert(made.size == (if (compress) 8 else 16))
      val second = ModelImport.prepare(model, alone, ImportSettings(compress), ImageCache(folder))
      ModelAssertions.assertSameModel(second, first, s"compress = $compress")
      if (compress) ModelAssertions.assertSameModel(second, expected, "without a cache")
      assert(timesOfFiles() == made)
    }
  }

  test("what is in the cache is not decoded") {
    val undecodable = EncodedImage("leaf", TestImages.bytes("images/rgba8.png").take(50))
    val map = TestModels.texture(undecodable)
    val material = Material("leaf", baseColorMap = map, normalMap = map, surfaceMap = map,
      slot = MaterialSlot("own", Map.empty, Map("map" -> SlotMap(map, MapRole.Data))))
    val model = TestModels.oneMaterial(material)
    val cache = ImageCache(folder)
    intercept[ModelException](ModelImport.prepare(model, alone, cache = cache))

    val uses = MaterialMaps(material).uses
    assert(uses.size == 4)
    for (use <- uses) cache.store(stored(use, TexelFormat.Bc7))
    val result = ModelImport.prepare(model, alone, cache = cache).root.parts(0).material
    assert(ModelAssertions.textures(result).map(_.image.name) == Vector.fill(4)("leaf"))
  }

  test("a surface map that is missing is made with the normals of a map that is there, and the other way round") {
    val model = TestModels.varied
    val expected = ModelImport.prepare(model, alone, cache = ImageCache(folder))
    for (missing <- files()) {
      Files.delete(missing)
      ModelAssertions.assertSameModel(ModelImport.prepare(model, alone, cache = ImageCache(folder)), expected, missing.toString)
      assert(files().size == 8)
    }
  }

  test("a file that is cut, empty, spoilt or of another format is a miss and is made anew") {
    val material = Material("wall", baseColorMap = TestModels.resource("photograph.jpg"))
    val use = MaterialMaps(material).uses(0)
    val cache = ImageCache(folder)
    val expected = ModelImport.prepare(TestModels.oneMaterial(material), alone, cache = cache)
    val content = ImageCache.contentOf(use, TexelFormat.Bc7)
    val file = cache.file(content)
    val whole = Files.readAllBytes(file)
    val other = stored(use, TexelFormat.Bc7)
    for ((name, spoil) <- Vector[(String, () => Any)](
      "cut" -> (() => Files.write(file, whole.take(whole.length - 1))),
      "empty" -> (() => Files.write(file, new Array[Byte](0))),
      "one bit of its texels" -> (() => Files.write(file, whole.updated(whole.length - 5, (whole(whole.length - 5) ^ 16).toByte))),
      "of another image" -> (() => {
        cache.store(TexelImage("wall", 4, 4, TexelFormat.Bc7, srgb = true, other.levels, content = "another"))
        Files.move(cache.file("another"), file, StandardCopyOption.REPLACE_EXISTING)
      }),
      "another file" -> (() => Files.write(file, whole.map(byte => (byte ^ 1).toByte))),
      "without sRGB" -> (() => KtxTexture.write(TexelImage("linear", 4, 4, TexelFormat.Bc7, srgb = false, other.levels), file)),
      "without its last mip" -> (() => KtxTexture.write(TexelImage("short", 4, 4, TexelFormat.Bc7, srgb = true, other.levels.init), file)))) {
      spoil()
      assert(cache.find(use, content, TexelFormat.Bc7) == null, name)
      ModelAssertions.assertSameModel(ModelImport.prepare(TestModels.oneMaterial(material), alone, cache = cache), expected, name)
      assert(Files.readAllBytes(file).sameElements(whole), name)
    }
  }

  test("a file of an engine that wrote no seals is used as it is and gets one, and that engine reads ours") {
    val material = Material("wall", baseColorMap = TestModels.resource("photograph.jpg"))
    val cache = ImageCache(folder)
    val expected = ModelImport.prepare(TestModels.oneMaterial(material), alone, cache = cache)
    val image = ModelAssertions.imageOf(expected.root.parts(0).material.baseColorMap)
    val file = cache.file(image.content.nn)
    val sealedBytes = Files.readAllBytes(file)
    // both the engine of before and this one look at the header and the levels
    ModelAssertions.assertSameImage(Ktx2Reader.read(image.name, FileMemory.read(file)), image, "ours")

    val marked = TexelImage(image.name, image.width, image.height, image.format, image.srgb, image.levels.map(level => StreamMemory.copy(level).fill(3)))
    KtxTexture.write(marked, file)
    val used = ModelImport.prepare(TestModels.oneMaterial(material), alone, cache = cache).root.parts(0).material.baseColorMap
    ModelAssertions.assertSameImage(ModelAssertions.imageOf(used), marked, "not made again")
    assert(Ktx2Reader.text(FileMemory.read(file), ImageSeal.key).nn == ImageSeal.of(image.content.nn, marked))
    assert(Files.size(file) == sealedBytes.length)
  }

  test("a raw image is named by its texels and its size") {
    def file(width: Int, height: Int, seed: Int, name: String = "noise"): String =
      ImageCache.contentOf(ImageUse.Numbers(TestImages.raw(name, TestImages.noise(width, height, seed))), TexelFormat.Bc7)

    assert(Vector(file(8, 2, seed = 1), file(2, 8, seed = 1), file(4, 4, seed = 1), file(4, 4, seed = 2)).distinct.size == 4)
    assert(file(4, 4, seed = 1, "again") == file(4, 4, seed = 1))
  }

  test("every part of a use changes the name of the file, the name of an image does not") {
    val a = TestImages.encoded("images/rgba8.png")
    val b = EncodedImage("changed", { val bytes = a.bytes.toArray(JAVA_BYTE); bytes(bytes.length - 1) = 1; bytes })
    val normals: ImageUse.Normals = new ImageUse.Normals(a, 1)
    import ImageUse.*
    val uses = Vector(
      Colors(a, opaque = true), Colors(b, opaque = true), Colors(a, opaque = false),
      CutOut(a, 0.5), CutOut(b, 0.5), CutOut(a, 0.51),
      Numbers(a), Numbers(b),
      normals, Normals(b, 1), Normals(a, 1.5),
      Surface(a, 1, null, 1, null), Surface(null, 1, a, 1, null), Surface(b, 1, null, 1, null), Surface(a, 0.5, null, 1, null),
      Surface(a, 1, a, 1, null), Surface(a, 1, b, 1, null), Surface(b, 1, a, 1, null), Surface(a, 1, a, 0.5, null),
      Surface(a, 1, null, 1, normals), Surface(a, 1, null, 1, new Normals(b, 1)),
      Surface(a, 1, null, 1, new Normals(a, 1.5)), Surface(null, 1, null, 1, normals))
    val names = for (use <- uses; format <- Vector(use.format(compress = true), TexelFormat.Rgba8)) yield ImageCache.contentOf(use, format)
    assert(names.distinct.size == 2 * uses.size)
    assert(ImageCache.contentOf(Numbers(EncodedImage("again", a.bytes.toArray(JAVA_BYTE))), TexelFormat.Bc7) == ImageCache.contentOf(Numbers(a), TexelFormat.Bc7))
  }

  test("a change of prepared texels raises the version") {
    def map(texel: (x: Int, y: Int) => Int): Texture =
      TestModels.texture(TestImages.png("map", TestImages.make(61, 64)(texel)))
    val waves = map((x, y) => Pixels.pack(4 * x, 3 * y + 7, (x * y) % 200, Math.min(9 * ((x * 5 + y * 3) % 40), 255)))
    val bumps = map((x, y) => Pixels.pack(100 + x % 7 * 8, 100 + (x + y) % 9 * 6, 230, 255))
    val leaves = Material("leaves", MaterialState.CutOut(0.6), roughness = 0.7, normalScale = 0.8, occlusionStrength = 0.5,
      baseColorMap = waves, normalMap = bumps, surfaceMap = waves, occlusionMap = bumps, emissionMap = waves,
      slot = MaterialSlot("own", Map.empty, Map("map" -> SlotMap(waves, MapRole.Data))))

    val digest = MessageDigest.getInstance("SHA-256")
    for (compress <- Vector(true, false)) {
      val prepared = ModelImport.prepare(TestModels.oneMaterial(leaves), alone, ImportSettings(compress)).root.parts(0).material
      for (texture <- ModelAssertions.textures(prepared); level <- ModelAssertions.imageOf(texture).levels) digest.update(level.asByteBuffer)
    }
    assert((ImageCache.version, HexFormat.of.formatHex(digest.digest).take(16)) == (3, "e7e76a87511d08df"),
      "the texels are others: raise ImageCache.version, or old caches give the old ones, and write both here")
  }

  test("many write one name while others read it: each reads a whole image, nothing else is left") {
    val use = ImageUse.Colors(TestImages.encoded("images/photograph.jpg"), opaque = true)
    val image = stored(use, TexelFormat.Bc7)
    ImageCache(folder).store(image)
    val jobs = for (i <- 0 until 400) yield (() => {
      val cache = ImageCache(folder)
      if (i % 2 == 0) cache.store(image) else ModelAssertions.assertSameImage(cache.find(use, image.content.nn, TexelFormat.Bc7).nn, image, "read")
    }): Callable[Unit]
    TestExecutors.pool(threads = 8)(_.invokeAll(jobs.asJava).forEach(_.get))
    assert(files() == Vector(ImageCache(folder).file(image.content.nn)))
  }

  test("a cache that cannot be written costs a note, not the model") {
    val model = TestModels.varied
    val notFolder = Files.writeString(folder.resolve("a file"), "")
    val prepared = ModelImport.prepare(model, alone, cache = ImageCache(notFolder))
    assert(prepared.notes.size == model.notes.size + 8)
    assert(prepared.notes.last.contains("is not in the cache"))
  }

  /** of 4 × 4 texels that no code of the import makes */
  private def stored(use: ImageUse, format: TexelFormat): TexelImage = {
    val formatOfUse = if (use.isInstanceOf[ImageUse.Normals]) TexelFormat.Bc5 else format
    TexelImage(use.name, 4, 4, formatOfUse, use.srgb, scala.collection.immutable.ArraySeq.fill(3)(summon[Arena].allocate(16).fill(7)),
      ImageCache.contentOf(use, formatOfUse))
  }
}
