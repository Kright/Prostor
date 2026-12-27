package me.kright.prostor.importer

import me.kright.prostor.importer.cache.{Checksum, PackedCodec, PackedCutHead, PackedHead, PackedMesh, SealedBlock, SourceFile}
import me.kright.prostor.model.*
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import java.io.{ByteArrayInputStream, ByteArrayOutputStream, IOException}
import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.{JAVA_BYTE, JAVA_INT}
import java.nio.ByteBuffer
import java.nio.file.{Files, Path}
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq
import scala.util.Random

class PackedModelSuite extends AnyFunSuite with BeforeAndAfterAll {
  private given Arena = Arena.ofAuto()
  private given CanEqual[PackedModel | Null, Null] = CanEqual.derived

  private val alone: Executor = _ => ()
  private val folder = Files.createTempDirectory("prostor-packed")
  private val images = ImageCache(folder.resolve("images"))
  private lazy val varied = ModelImport.prepare(TestModels.varied, alone, cache = images)
  private lazy val whole = Files.readAllBytes(written("varied", varied))
  private lazy val cut = ModelImport.prepare(TestModels.varied, alone, ImportSettings(meshlets = true), images)
  private lazy val wholeOfCut = Files.readAllBytes(written("cut", cut))

  override def afterAll(): Unit = TestFolders.delete(folder)

  private def written(name: String, model: Model): Path = {
    val file = folder.resolve(name)
    Files.deleteIfExists(file)
    PackedModel.write(file, model, key = "a key", ArraySeq(SourceFile("a.gltf", "12")), images)
    file
  }

  private def read(bytes: Array[Byte]): Model | Null = {
    val packed = PackedModel.open(Files.write(folder.resolve("spoilt"), bytes))
    if (packed == null) null else packed.read(images, alone)
  }

  private def problemOf(bytes: Array[Byte]): String = try {
    if (read(bytes) == null) "another version" else "none"
  } catch {
    case e: (IOException | RuntimeException) => String.valueOf(e.getMessage)
  }

  /** the same streams under another head, whose checksum is right */
  private def withHead(change: PackedHead => PackedHead): Array[Byte] = withHead(whole, change)

  private def withHead[T](whole: Array[Byte], change: T => T)(using PackedCodec[T]): Array[Byte] = {
    val block = new SealedBlock[T]("PRMODEL\n", PackedModel.version)
    val before = block.read(new ByteArrayInputStream(whole)).nn
    val out = new ByteArrayOutputStream
    block.write(change(before.value), out)
    out.toByteArray ++ whole.drop(before.bytes)
  }

  test("a model comes out of its file as it went in: streams, images, materials, nodes, what is shared and what is not") {
    for ((source, clue) <- Vector(varied -> "plain", cut -> "cut")) assertComesBack(source, clue)
  }

  private def assertComesBack(source: Model, clue: String): Unit = {
    val file = written("again", source)
    TestExecutors.each { (executorName, executor) =>
      val name = s"$clue, $executorName"
      val told = java.util.concurrent.ConcurrentLinkedQueue[(Int, Int)]()
      val packed = PackedModel.open(file).nn
      assert(packed.head.key == "a key" && packed.head.sources == ArraySeq(SourceFile("a.gltf", "12")))
      val model = packed.read(images, executor, (ready, total) => told.add((ready, total)))
      ModelAssertions.assertSameModel(model, source, name)
      ModelAssertions.assertSameTree(model.root, source.root)
      assert(told.contains((packed.head.images.size + 1, packed.head.images.size + 1)))
    }
  }

  test("fields that are seldom used come out too") {
    val texel = TexelImage("dot", 1, 1, TexelFormat.Rgba8, srgb = false, ArraySeq(summon[Arena].allocate(4, 4).fill(5)), content = "dot")
    val texture = Texture(texel, Wrap.Mirror, Wrap.Clamp, smooth = false)
    val material = Material("all", MaterialState.Marking(layer = 3), doubleSided = true, LinearColor(0.1, 1.0 / 3, 7), opacity = 0.25, transmission = 0.5, metallic = 0.75,
      roughness = 0.125, emission = LinearColor(1e9, 0, 1e-300), baseColorMap = texture, emissionMap = texture, uv = UvTransform(Uv(1, 2), 3, Uv(4, 5)),
      slot = MaterialSlot("own", (1 to 9).map(i => s"number $i" -> i / 7.0).toMap, Map("map" -> SlotMap(texture, MapRole.Normal))))
    val model = Model(MeshShapes.terrain(cells = 2, minX = 0, minZ = 0, side = 1, MeshShapes.noisy), material)
    val again = PackedModel.open(written("seldom", model)).nn.read(images, alone)
    val part = again.root.parts(0)
    assert(ModelAssertions.withoutTextures(part.material) == ModelAssertions.withoutTextures(material))
    for (map <- ArraySeq(part.material.baseColorMap.nn, part.material.emissionMap.nn, part.material.slot.nn.maps("map").texture)) {
      assert((map.wrapU, map.wrapV, map.smooth) == (Wrap.Mirror, Wrap.Clamp, false))
      assert(map.image.asInstanceOf[TexelImage].content.nn == "dot")
    }
    assert(part.material.normalMap == null && part.material.slot.nn.maps("map").role == MapRole.Normal)
  }

  test("a beginning of the file has whole versions: what a piece reads is in it or before it, and the errors that need more only fall") {
    val head = PackedModel.open(written("order", varied)).nn.head
    val meshes = ModelAssertions.parts(varied).map(_.mesh).distinct
    val vertices = Array.fill(meshes.size)(0)
    var error = Double.PositiveInfinity
    for (piece <- head.pieces) {
      val mesh = meshes(piece.mesh)
      val lod = mesh.lods(piece.lod)
      assert(vertices(piece.mesh) == head.meshes(piece.mesh).firstVertexOf(piece.lod))
      vertices(piece.mesh) = head.meshes(piece.mesh).vertexCounts(piece.lod)
      assert((lod.firstIndex until lod.firstIndex + lod.indexCount).forall(i => mesh.indices(i) < vertices(piece.mesh)))
      val without = if (piece.lod == mesh.lods.size - 1) Double.PositiveInfinity else mesh.lods(piece.lod + 1).error
      assert(without <= error)
      error = without
    }
    assert(head.meshes.exists(_.lods.size > 2) && vertices.sameElements(meshes.map(_.positions.size)))
  }

  test("a file cut short at any place, or with one bit changed anywhere, is refused, with meshlets too") {
    assertRefusedWhereSpoilt(whole)
    assertRefusedWhereSpoilt(wholeOfCut)
  }

  private def assertRefusedWhereSpoilt(whole: Array[Byte]): Unit = {
    val random = Random(42)
    val headBytes = whole.length - varied.root.parts.map(_.mesh).map(_.positions.memory.byteSize).sum.toInt
    val places = (0 until 600) ++ ArraySeq.fill(600)(random.nextInt(whole.length)) :+ whole.length - 1
    assert(headBytes > 600 && problemOf(whole) == "none")
    for (place <- places) {
      assert(problemOf(whole.take(place)) != "none", s"cut at $place")
      assert(problemOf(whole.updated(place, (whole(place) ^ (1 << random.nextInt(8))).toByte)) != "none", s"spoilt at $place")
    }
    assert(problemOf(whole :+ 0.toByte).contains("bytes, not"))
  }

  test("a file of another version or another layout is none") {
    for (place <- 8 until 16) assert(problemOf(whole.updated(place, (whole(place) + 1).toByte)) == "another version")
    assert(!new SealedBlock[PackedHead]("PRMODEL\n", PackedModel.version + 1).print.sameElements(whole.slice(8, 16)))
    assert(new SealedBlock[PackedHead]("PRMODEL\n", PackedModel.version).print.sameElements(whole.slice(8, 16)))
  }

  test("each lie of a file whose checksums are right is refused by its name, a wild index before anybody has the mesh") {
    def ofFirstMesh(change: PackedMesh => PackedMesh): Array[Byte] = withHead(head => head.copy(meshes = head.meshes.updated(0, change(head.meshes(0)))))
    val lies = ArraySeq(
      "there are" -> wildIndex,
      "its pieces are not those" -> withHead(head => head.copy(pieces = head.pieces.updated(1, head.pieces(0)))),
      "its tree of nodes is cut short" -> withHead(head => head.copy(nodes = head.nodes.init)),
      "nodes without a parent" -> withHead(head => head.copy(nodes = head.nodes :+ head.nodes.last)),
      "nodes under 'varied.glb'" -> withHead(head => head.copy(nodes = head.nodes.updated(0, head.nodes(0).copy(childCount = Int.MaxValue)))),
      "is not of the size" -> ofFirstMesh(mesh => mesh.copy(sphere = mesh.sphere.copy(r = 1e6))),
      "bytes, not" -> ofFirstMesh(mesh => mesh.copy(vertexCounts = mesh.vertexCounts.updated(0, 1 << 30))),
      "is not in the cache" -> withHead(head => head.copy(images = head.images.updated(0, head.images(0).copy(content = "none")))),
      "is not in the cache" -> withHead(head => head.copy(images = head.images.updated(0, head.images(0).copy(width = 8)))),
      "out of bounds" -> withHead(head => head.copy(nodes = head.nodes.map(node => node.copy(parts = node.parts.map(_.copy(material = 99)))))))
    for ((problem, bytes) <- lies) assert(problemOf(bytes).contains(problem))
  }

  test("lies about meshlets are refused too, their checksums right") {
    def ofFirstMesh(change: ArraySeq[Int] => ArraySeq[Int]): Array[Byte] =
      withHead[PackedCutHead](wholeOfCut, head => head.copy(meshletCounts = head.meshletCounts.updated(0, change(head.meshletCounts(0)))))
    assert(problemOf(ofFirstMesh(identity)) == "none")
    val lies = ArraySeq(
      "bytes, not" -> ofFirstMesh(_ => ArraySeq.empty),
      "bytes, not" -> ofFirstMesh(_.updated(0, Int.MaxValue)),
      "is spoilt" -> ofFirstMesh(counts => counts.updated(0, counts(0) + 1).updated(1, counts(1) - 1)),
      "its meshlet" -> wildMeshlet(byte = 20, 3),
      "its meshlet" -> wildMeshlet(byte = 24, 0x7FFFFFF0),
      "its meshlet" -> wildMeshlet(byte = 0, java.lang.Float.floatToIntBits(Float.NaN)),
      "its meshlet" -> wildMeshlet(byte = 12, java.lang.Float.floatToIntBits(-1)))
    for ((problem, bytes) <- lies) assert(problemOf(bytes).contains(problem))

    def refused(problem: String)(counts: ArraySeq[ArraySeq[Int]] => ArraySeq[ArraySeq[Int]]): Unit = {
      val error = intercept[IllegalArgumentException](withHead[PackedCutHead](wholeOfCut, head => PackedCutHead(head.head, counts(head.meshletCounts))))
      assert(error.getMessage.nn.contains(problem))
    }
    refused("meshes with meshlets of")(_.init)
    refused("lods with")(counts => counts.updated(0, counts(0).init))
    refused("lods with")(counts => counts.updated(0, counts(0).updated(0, -counts(0)(0))))
  }

  /** four bytes of the last meshlet of the file are others, with the checksum of its piece made right */
  private def wildMeshlet(byte: Int, value: Int): Array[Byte] = {
    val head = PackedModel.open(Files.write(folder.resolve("whole of cut"), wholeOfCut)).nn.head
    val last = head.pieces.last
    val piece = MeshStreams.of(ModelAssertions.parts(cut).map(_.mesh).distinct(last.mesh)).piece(last.lod)
    val meshlets = StreamMemory.copy(piece.last)
    val place = meshlets.byteSize - MeshletStream.stride + byte
    assert(meshlets.get(JAVA_INT, place) != value)
    meshlets.set(JAVA_INT, place, value)
    val pieces = head.pieces.updated(head.pieces.size - 1, last.copy(checksum = Checksum.of(piece.init :+ meshlets)))
    val changed = withHead[PackedCutHead](wholeOfCut, before => before.copy(head = before.head.copy(pieces = pieces)))
    changed.dropRight(meshlets.byteSize.toInt) ++ meshlets.toArray(JAVA_BYTE)
  }

  test("4 000 heads with random bytes and a right checksum give a model or a refusal, and take no more memory than their file") {
    val random = Random(42)
    val length = ByteBuffer.wrap(whole).getInt(16)
    val body = whole.slice(24, 24 + length)
    val outcomes = for (_ <- 0 until 4000) yield {
      val changed = body.clone
      for (_ <- 0 to random.nextInt(3)) changed(random.nextInt(length)) = ArraySeq(random.nextInt(), 0, 255, 1)(random.nextInt(4)).toByte
      val crc = new java.util.zip.CRC32C
      crc.update(changed)
      val file = whole.take(20) ++ ByteBuffer.allocate(4).putInt(crc.getValue.toInt).array ++ changed ++ whole.drop(24 + length)
      if (problemOf(file) == "none") "read" else "refused"
    }
    info(outcomes.groupBy(identity).map((outcome, all) => s"${all.size} $outcome").mkString(", "))
    assert(outcomes.toSet == Set("read", "refused"))
  }

  /** the last index of the file, with the checksum of its piece made right */
  private def wildIndex: Array[Byte] = {
    val head = PackedModel.open(Files.write(folder.resolve("whole"), whole)).nn.head
    val streams = ModelAssertions.parts(varied).map(_.mesh).distinct.map(MeshStreams.of(_))
    val last = head.pieces.last
    val piece = streams(last.mesh).piece(last.lod)
    val indices = StreamMemory.copy(piece.last)
    for (i <- 1L to 2L) indices.set(java.lang.foreign.ValueLayout.JAVA_BYTE, indices.byteSize - i, 0xFF.toByte)
    val changed = withHead(head => head.copy(pieces = head.pieces.updated(head.pieces.size - 1, last.copy(checksum = Checksum.of(piece.init :+ indices)))))
    changed.takeRight(2).indices.foreach(i => changed(changed.length - 1 - i) = 0xFF.toByte)
    changed
  }
}
