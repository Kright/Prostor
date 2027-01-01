package me.kright.prostor.importer

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.importer.cache.{Checksum, PackedHead, SealedBlock}
import me.kright.prostor.model.*
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import java.io.ByteArrayOutputStream
import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.nio.file.{Files, Path}
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq

/** A part of a prepared model against the whole of it. */
class PackedLevelsSuite extends AnyFunSuite with BeforeAndAfterAll {
  private given Arena = Arena.ofAuto()

  private val alone: Executor = _ => ()
  private val folder = Files.createTempDirectory("prostor-levels")
  private val images = ImageCache(folder.resolve("images"))
  private val grains = ArraySeq(0, 1e-3, 3e-3, 0.01, 0.03, 0.1, 0.3, 1, 10, Double.PositiveInfinity)

  private def noise(seed: Int, width: Int = 1024, height: Int = 512): Texture = TestModels.texture(TestImages.png(s"noise $seed", TestImages.noise(width, height, seed)))

  /** a hill twice, the larger of 3 m a metre of it, with an image; one of a type of the program with another; and one that nobody draws */
  private def modelOf(meshlets: Boolean): Model = {
    def hill(minX: Double, side: Double = 2): Mesh = MeshShapes.terrain(cells = 40, minX, minZ = 0, side, (x, z) => 0.2 * MeshShapes.noisy(x, z))

    val first = hill(minX = 0)
    val ground = Material("ground", baseColorMap = noise(1), normalMap = noise(2))
    val own = Material("own", slot = MaterialSlot("paint", Map.empty, Map("flakes" -> SlotMap(noise(3), MapRole.Color))))
    val large = Node("large", Placement(Pga3dMotor.id, scale = 3), ArraySeq(MeshPart(first, ground)), ArraySeq.empty)
    val parts = ArraySeq(MeshPart(first, ground), MeshPart(hill(minX = 2), own), MeshPart(hill(minX = 4), ground, MeshUse.Collision))
    ModelImport.prepare(new Model(Node("hills", Placement.id, parts, ArraySeq(large)), ArraySeq.empty), alone, ImportSettings(meshlets = meshlets), images)
  }

  private final class Prepared(meshlets: Boolean) {
    val file: Path = folder.resolve(s"hills, meshlets $meshlets")
    PackedModel.write(file, modelOf(meshlets), key = "", ArraySeq.empty, images)
    val packed: PackedModel = PackedModel.open(file).nn
    val whole: (model: Model, meshes: ArraySeq[Mesh]) = packed.readLevels(packed.whole, images, alone)
  }

  private lazy val plain = new Prepared(meshlets = false)
  private lazy val cut = new Prepared(meshlets = true)
  private def file: Path = plain.file
  private def packed: PackedModel = plain.packed
  private def whole: (model: Model, meshes: ArraySeq[Mesh]) = plain.whole

  override def afterAll(): Unit = TestFolders.delete(folder)

  private def numberOf(image: TexelImage): Int = packed.head.images.indexWhere(_.content == ImageCache.contentOf(image))

  private def imagesOf(model: Model): ArraySeq[TexelImage] =
    ModelAssertions.parts(model).flatMap(part => ModelAssertions.textures(part.material)).map(ModelAssertions.imageOf).distinctBy(_.content.nn)

  /** the bytes of the vertices of a triangle after another, whatever their numbers */
  private def cornersOf(mesh: Mesh, lod: Int): Seq[(Pga3dPoint, Double, Double, Pga3dVector)] =
    for (i <- mesh.lods(lod).firstIndex until mesh.lods(lod).firstIndex + mesh.lods(lod).indexCount; v = mesh.indices(i)) yield
      (mesh.positions(v), mesh.surface.u(v), mesh.surface.v(v), mesh.surface.normal(v))

  private def requirePart(part: Mesh, of: Mesh, firstLod: Int): Unit = {
    assert(part.firstLod == firstLod && part.box == of.box && part.sphere == of.sphere && SeenArea.of(part) == SeenArea.of(of))
    val missing = part.missing
    val errors = if (missing == null) ArraySeq.empty[Double] else missing.errors
    assert(errors ++ part.lods.map(_.error) == of.lods.map(_.error))
    for (i <- part.lods.indices) assert(cornersOf(part, i) == cornersOf(of, firstLod + i) && piecesOf(part, i) == piecesOf(of, firstLod + i))
  }

  /** with ranges from the first index of the version; none of a mesh that is not cut */
  private def piecesOf(mesh: Mesh, lod: Int): Seq[(Pga3dPoint, Double, Pga3dVector, Double, Int, Int)] = {
    val meshlets = mesh.meshlets
    if (meshlets == null) Seq.empty else {
      val pieces = meshlets.pieces
      for (i <- meshlets.first(lod) until meshlets.first(lod) + meshlets.count(lod)) yield
        (pieces.center(i), pieces.radius(i), pieces.axis(i), pieces.cutoff(i), pieces.firstIndex(i) - mesh.lods(lod).firstIndex, pieces.indexCount(i))
    }
  }

  private def requireEnd(part: TexelImage, of: TexelImage, first: Int): Unit = {
    assert(ImageCache.contentOf(part) == ImageCache.contentOf(of) && part.width == Math.max(of.width >> first, 1) && part.levels.size == of.levels.size - first)
    for ((ours, theirs) <- part.levels.zip(of.levels.drop(first))) assert(ours.mismatch(theirs) == -1)
  }

  test("what is read for a grain is the end of the whole model: its coarse versions, small levels, and all that is known of the rest") {
    val seen = for (grain <- grains) yield {
      val levels = packed.levelsFor(grain)
      val part = packed.readLevels(levels, images, alone)
      for (i <- packed.head.meshes.indices) requirePart(part.meshes(i), whole.meshes(i), levels.lods(i))
      for ((ours, theirs) <- imagesOf(part.model).zip(imagesOf(whole.model))) {
        requireEnd(ours, theirs, levels.levels(numberOf(theirs)))
      }
      levels
    }
    info(seen.distinct.mkString("; "))
    assert(seen.head == packed.whole && seen.distinct.size > 4)
    for ((fine, coarse) <- seen.zip(seen.tail)) {
      assert(fine.lods.zip(coarse.lods).forall(_ <= _) && fine.levels.zip(coarse.levels).forall(_ <= _))
    }
  }

  test("a mesh errs by less than the grain where it stands the largest, and no coarser version does; one of a type of the program is whole") {
    val scales = ArraySeq(3.0, 1.0, 0.0)
    assert(packed.head.meshes.map(_.scale) == scales && packed.head.meshes.map(_.isWhole) == ArraySeq(false, true, false))
    for (grain <- grains.tail) {
      val lods = packed.levelsFor(grain).lods
      val errors = whole.meshes(0).lods.map(_.error * 3)
      assert(errors(lods(0)) < grain && errors.lift(lods(0) + 1).forall(_ >= grain) && lods(1) == 0)
    }
  }

  test("an image begins at the first level whose texels are no smaller than the grain, never has less than 128, and is whole for a type of the program") {
    val colors = numberOf(imagesOf(whole.model)(0))
    // of 2 m and its hills, 3 times as large, of uv along x and z
    val flat = 3 / Math.sqrt(1024 * 512)
    assert(packed.head.texels(colors) > flat && packed.head.texels(colors) < 2 * flat)
    for (grain <- grains) {
      val level = packed.levelsFor(grain).levels(colors)
      val texel = packed.head.texels(colors)
      assert(level == 3 || texel * (1 << level) >= grain)
      assert(level == 0 || texel * (1 << (level - 1)) < grain)
    }
    val ofOwn = packed.head.texels.indexOf(Double.PositiveInfinity)
    assert(ofOwn >= 0 && packed.levelsFor(Double.PositiveInfinity).levels(ofOwn) == 0)
    for (grain <- ArraySeq(-1.0, Double.NaN)) assert(intercept[IllegalArgumentException](packed.levelsFor(grain)).getMessage.contains("a grain of"))
  }

  test("the size of a texel does not follow a sliver, repeats of the uv make it smaller, and without uv it is nothing") {
    def texelOf(mesh: Mesh, uv: UvTransform = UvTransform.identity): Double = {
      val image = TestImages.blocks(256, 256, TexelFormat.Bc7, srgb = true)
      new ModelUses(Model(mesh, Material("one", baseColorMap = TestModels.texture(image), uv = uv))).texelOf(image)
    }

    val plane = MeshShapes.terrain(cells = 40, minX = 0, minZ = 0, side = 2, (_, _) => 0)
    val exact = texelOf(plane)
    assert(exact >= 1.0 / 256 && exact < Math.pow(2, 0.126) / 256)
    assert(Math.abs(texelOf(plane, UvTransform(Uv(0, 0), 0, Uv(4, 4))) / exact - 0.25) < 1e-9)
    assert(texelOf(MeshShapes.sphere(rings = 8)) == 0)

    plane.surface.setUv(0, 0.049f, 0.049f)
    assert(texelOf(plane) == exact)
  }

  test("the size of a texel is that of the version that spreads the image the widest: a tree far away reads one small picture of an atlas") {
    def texelOf(mesh: Mesh): Double = {
      val image = TestImages.blocks(256, 256, TexelFormat.Bc7, srgb = true)
      new ModelUses(Model(mesh, Material("one", baseColorMap = TestModels.texture(image)))).texelOf(image)
    }

    val near = MeshShapes.terrain(cells = 4, minX = 0, minZ = 0, side = 2, (_, _) => 0)
    val far = MeshShapes.terrain(cells = 4, minX = 0, minZ = 0, side = 2, (_, _) => 0)
    for (i <- 0 until far.positions.size) far.surface.setUv(i, far.surface.u(i) / 8, far.surface.v(i) / 8)
    assert(texelOf(Mesh.ofVersions("tree", near -> 0.0, far -> 0.1)) == texelOf(far))
    assert(texelOf(far) > 7 * texelOf(near))
  }

  test("coarse versions come with their own meshlets, whose ranges are of the indices that are there") {
    val (packed, whole) = (cut.packed, cut.whole)
    assert(whole.meshes.map(_.meshlets != null) == ArraySeq(true, true, false))
    ModelAssertions.assertSameModel(whole.model, modelOf(meshlets = true), "read whole")
    for (lod <- whole.meshes(0).lods.indices) {
      val part = packed.readLevels(packed.whole.copy(lods = ArraySeq(lod, 0, 0)), images, alone).meshes(0)
      assert(part.meshlets.nn.pieces.firstIndex(0) == 0 && part.meshlets.nn.pieces.size == part.lods.indices.map(i => whole.meshes(0).meshlets.nn.count(lod + i)).sum)
      requirePart(part, whole.meshes(0), firstLod = lod)
    }
    for ((before, after) <- ArraySeq(packed.levelsFor(1) -> packed.whole, packed.whole -> packed.levelsFor(1))) {
      requirePart(packed.readChanged(before, after, images, alone).meshes(0).mesh, whole.meshes(0), after.lods(0))
    }
  }

  test("what changes between two grains is read alone, finer and coarser") {
    val (coarse, fine) = (packed.levelsFor(1), packed.levelsFor(0.003))
    for ((before, after) <- ArraySeq(coarse -> fine, fine -> coarse)) {
      val changed = packed.readChanged(before, after, images, alone)
      assert(changed.meshes.map(_.number) == ArraySeq(0) && changed.images.size == 3)
      requirePart(changed.meshes(0).mesh, whole.meshes(0), after.lods(0))
      for (image <- changed.images) {
        val number = numberOf(image)
        requireEnd(image, imagesOf(whole.model).find(numberOf(_) == number).get, after.levels(number))
      }
      val nothing = packed.readChanged(after, after, images, alone)
      assert(nothing.meshes.isEmpty && nothing.images.isEmpty)
    }
  }

  test("a spoilt piece is refused by who reads it, and who does not never knows") {
    val bytes = Files.readAllBytes(file)
    val finest = bytes.updated(bytes.length - 1, (bytes.last ^ 1).toByte)
    val last = packed.head.pieces.last
    assert(last.lod == 0)
    val spoilt = PackedModel.open(Files.write(folder.resolve("spoilt"), finest)).nn
    val coarse = packed.levelsFor(1)
    val some = coarse.copy(lods = coarse.lods.updated(last.mesh, 1))
    requirePart(spoilt.readLevels(some, images, alone).meshes(last.mesh), whole.meshes(last.mesh), firstLod = 1)
    assert(intercept[IllegalArgumentException](spoilt.readLevels(coarse.copy(lods = coarse.lods.updated(last.mesh, 0)), images, alone)).getMessage.contains("is spoilt"))
    val cut = PackedModel.open(Files.write(folder.resolve("cut"), bytes.init)).nn
    assert(intercept[IllegalArgumentException](cut.readLevels(coarse, images, alone)).getMessage.contains("bytes, not"))
  }

  test("the large levels of an image may be spoilt or cut off for who reads the small ones; a spoilt small one is refused") {
    val wanted = packed.head.images(0)
    val path = images.file(wanted.content)
    val bytes = Files.readAllBytes(path)
    val expected = images.read(wanted)
    val small = expected.levels.drop(2).map(_.byteSize).sum
    try {
      Files.write(path, bytes.updated(bytes.length - 1, (bytes.last ^ 1).toByte))
      requireEnd(images.read(wanted, first = 2), expected, first = 2)
      assert(intercept[IllegalArgumentException](images.read(wanted)).getMessage.contains("spoilt"))
      val largest = expected.levels.take(2).map(_.byteSize).sum.toInt
      Files.write(path, bytes.dropRight(largest))
      requireEnd(images.read(wanted, first = 2), expected, first = 2)
      for (place <- ArraySeq(bytes.length - largest - 1, bytes.length - largest - small.toInt / 2, 80 + 2 * 24, 12)) {
        Files.write(path, bytes.updated(place, (bytes(place) ^ 1).toByte))
        assert(intercept[IllegalArgumentException](images.read(wanted, first = 2)).getMessage.contains("spoilt"), s"at $place")
      }
      val placeOfLevel2 = 80 + 2 * 24
      for ((from, to) <- ArraySeq((placeOfLevel2, placeOfLevel2 + 16), (placeOfLevel2 + 7, placeOfLevel2 + 8))) {
        Files.write(path, bytes.patch(from, Array.fill[Byte](to - from)(if (to - from == 1) 0x7F else 0), to - from))
        assert(intercept[IllegalArgumentException](images.read(wanted, first = 2)).getMessage.contains("spoilt"), s"$from to $to")
      }
    } finally Files.write(path, bytes)
  }

  test("a head that gives a coarse version fewer vertices than it has, with right checksums, is refused when that version alone is read") {
    val before = packed.head
    val told = before.meshes(0)
    val last = told.lods.size - 1
    val lie = told.copy(vertexCounts = told.vertexCounts.updated(last, told.vertexCounts(last) - 1))
    val streams = whole.meshes.map(MeshStreams.of(_)).updated(0, new MeshStreams(lie, firstLod = 0, whole.meshes(0).positions, whole.meshes(0).surface, null, whole.meshes(0).indices))
    val pieces = before.pieces.map(piece => (piece = piece, memory = streams(piece.mesh).piece(piece.lod)))
    val out = new ByteArrayOutputStream
    new SealedBlock[PackedHead]("PRMODEL\n", PackedModel.version)
      .write(before.copy(meshes = before.meshes.updated(0, lie), pieces = pieces.map(it => it.piece.copy(checksum = Checksum.of(it.memory)))), out)
    for (it <- pieces; memory <- it.memory) out.write(memory.toArray(JAVA_BYTE))
    val lying = PackedModel.open(Files.write(folder.resolve("lying"), out.toByteArray)).nn
    requirePart(lying.readLevels(packed.whole, images, alone).meshes(0), whole.meshes(0), firstLod = 0)
    val levels = packed.whole.copy(lods = packed.whole.lods.updated(0, last))
    assert(intercept[IllegalArgumentException](lying.readLevels(levels, images, alone)).getMessage.contains(s"there are ${lie.vertexCounts(last)} vertices"))
  }

  test("a cache opens a prepared model as a file, makes it if it is not there or has lost an image, and makes anew what was discarded") {
    val source = TestTable.write(folder.resolve("source/table.gltf"))
    val cache = ModelCache(folder.resolve("cache"))
    var reads = 0
    val table = ModelSource.whole(source) { files =>
      reads += 1
      GltfReader.read(source, files)
    }

    def open(): PackedModel = cache.open(table, alone)

    val first = open()
    assert(reads == 1 && first.file.equals(cache.file(table)))
    val expected = first.read(cache.images, alone)
    assert(open().head.images == first.head.images && reads == 1)
    Files.delete(cache.images.file(first.head.images(0).content))
    ModelAssertions.assertSameModel(open().read(cache.images, alone), expected, "without its image")
    assert(reads == 2)
    cache.discard(first)
    ModelAssertions.assertSameModel(open().read(cache.images, alone), expected, "discarded")
    assert(reads == 3)
  }
}
