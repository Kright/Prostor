package me.kright.prostor.importer

import me.kright.prostor.importer.files.{BlockUnpacker, KtxTexture}
import me.kright.prostor.importer.leaves.{CutOutMasks, ShownTriangles}
import me.kright.prostor.model.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, MemorySegment}
import java.nio.file.Files
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq

/** Images whose files hold blocks and mips, through a whole import. */
class ReadyImagesSuite extends AnyFunSuite {
  import ModelAssertions.*

  private given Arena = Arena.ofAuto()

  private val alone: Executor = _ => ()

  private def importOf(material: Material, compress: Boolean = true, cache: ImageCache | Null = null, maxBytes: Long = 1L << 20): Model =
    ModelImport.prepare(TestModels.oneMaterial(material), alone, ImportSettings(compress, maxImageBytes = maxBytes), cache)

  private def materialOf(model: Model): Material = model.root.parts(0).material

  private def file(name: String, image: TexelImage): Texture = TestModels.texture(EncodedImage(name, DdsBytes.of(image)))

  private val colors = TestImages.blocks(64, 32, TexelFormat.Bc1, srgb = true)
  private val leaves = TestImages.blocks(64, 32, TexelFormat.Bc3, srgb = true)
  private val normals = TestImages.blocks(32, 32, TexelFormat.Bc5, srgb = false)
  private val surface = TestImages.blocks(16, 16, TexelFormat.Bc2, srgb = false)

  /** 4 × 4 blocks of BC3, those of the first column with an alpha of 255, others with 0 */
  private val quarterThere: TexelImage = {
    val level = summon[Arena].allocate(256)
    for (block <- 0 until 16 by 4) level.asSlice(block * 16, 2).fill(255.toByte)
    TexelImage("quarter", 16, 16, TexelFormat.Bc3, srgb = true, ArraySeq(level, summon[Arena].allocate(64)))
  }

  private val everything = Material("wall", baseColorMap = file("colors", colors), normalMap = file("normals", normals),
    surfaceMap = file("surface", surface), emissionMap = file("leaves", leaves), roughness = 0.7,
    slot = MaterialSlot("own", Map.empty, Map("mask" -> SlotMap(file("mask", colors), MapRole.Data))))

  test("the blocks of every map come through as they are, sRGB by the map that holds them; numbers stay beside them") {
    val imported = importOf(everything)
    val wall = materialOf(imported)
    for ((texture, source, srgb) <- Vector((wall.baseColorMap, colors, true), (wall.normalMap, normals, false), (wall.surfaceMap, surface, false),
      (wall.emissionMap, leaves, true), (wall.slot.nn.maps("mask").texture, colors, false))) {
      val image = imageOf(texture)
      assert((image.width, image.height, image.format, image.srgb) == (source.width, source.height, source.format, srgb))
      assert(image.levels.size == source.levels.size && image.levels.zip(source.levels).forall(_.mismatch(_) == -1))
    }
    assert(wall.roughness == 0.7)
    assert(imported.notes.isEmpty)
  }

  test("KTX2 comes through as DDS does") {
    val folder = Files.createTempDirectory("prostor")
    val path = folder.resolve("colors.ktx2")
    KtxTexture.write(colors, path)
    val texture = TestModels.texture(EncodedImage("random", Files.readAllBytes(path)))
    Files.delete(path)
    Files.delete(folder)
    assertSameImage(imageOf(materialOf(importOf(Material("wall", baseColorMap = texture))).baseColorMap), colors, "KTX2")
  }

  test("a file in the arena of the result is not copied, one of another arena or of the heap is") {
    val bytes = DdsBytes.of(colors)
    val here = StreamMemory.copy(MemorySegment.ofArray(bytes))
    val elsewhere = StreamMemory.copy(MemorySegment.ofArray(bytes))(using Arena.ofAuto())
    for ((memory, isCopied) <- Vector(here -> false, elsewhere -> true, MemorySegment.ofArray(bytes) -> true)) {
      val image = imageOf(materialOf(importOf(Material("wall", baseColorMap = TestModels.texture(new EncodedImage("random", memory))))).baseColorMap)
      assertSameImage(image, colors, "the file")
      assert(image.levels.forall(_.asOverlappingSlice(memory).isEmpty == isCopied))
    }
  }

  test("a cut-out keeps the levels of 8 texels a side and more, as one that is prepared") {
    val material = Material("leaves", MaterialState.CutOut(0.5), baseColorMap = file("leaves", leaves))
    val found = imageOf(materialOf(importOf(material)).baseColorMap)
    assert(found.levels.size == 3 && found.levels.zip(leaves.levels).forall(_.mismatch(_) == -1))
  }

  test("without blocks the same levels come in RGBA8, those of an image in memory too") {
    val inMemory = everything.copy(baseColorMap = TestModels.texture(colors))
    for (material <- Vector(everything, inMemory)) {
      val wall = materialOf(importOf(material, compress = false))
      for ((texture, source) <- Vector(wall.baseColorMap -> colors, wall.normalMap -> normals, wall.surfaceMap -> surface, wall.emissionMap -> leaves)) {
        val image = imageOf(texture)
        assert((image.format, image.srgb, image.levels.size) == (TexelFormat.Rgba8, source.srgb, source.levels.size))
        for (level <- image.levels.indices) {
          val expected = BlockUnpacker.unpack(source.levels(level), source.format, source.levelWidth(level), source.levelHeight(level))
          assert(image.levels(level).mismatch(expected.memory) == -1, s"${source.format}, level $level")
        }
      }
    }
  }

  test("a file with one level alone is a picture as a PNG is: it gets mips, but for BC7") {
    val single = TexelImage("single", 64, 32, TexelFormat.Bc1, srgb = true, colors.levels.take(1))
    val pixels = BlockUnpacker.unpack(colors.levels(0), TexelFormat.Bc1, 64, 32)
    val found = imageOf(materialOf(importOf(Material("wall", baseColorMap = file("single", single)))).baseColorMap)
    val expected = imageOf(materialOf(importOf(Material("wall", baseColorMap = TestModels.texture(TestImages.png("single", pixels))))).baseColorMap)
    assertSameImage(found, expected, "single")
    assert(found.levels.size == 7)

    val ofBc7 = TestImages.blocks(4, 4, TexelFormat.Bc7, srgb = true).levels(0)
    val large = TexelImage("large", 16, 4, TexelFormat.Bc7, srgb = true, ArraySeq(StreamMemory.copy(summon[Arena].allocate(64).copyFrom(ofBc7))))
    val kept = Material("wall", baseColorMap = TestModels.texture(EncodedImage("large", DdsBytes.of(large, dxgi = 99))))
    assertSameImage(imageOf(materialOf(importOf(kept)).baseColorMap), large, "BC7")
  }

  test("what cannot be packed with ready maps is told") {
    val photograph = TestModels.resource("photograph.jpg")
    assert(importOf(Material("mixed", normalMap = file("normals", normals), surfaceMap = photograph, occlusionMap = file("surface", surface))).notes == ArraySeq(
      "material 'mixed': occlusion left out, for it or the surface map is prepared already",
      "material 'mixed': roughness is not widened by the normal map, for that is prepared already"))
  }

  test("maxBytes counts blocks as they are, and texels where they are unpacked") {
    val wall = Material("wall", baseColorMap = file("colors", colors))
    val bytes = DdsBytes.of(colors).length
    importOf(wall, maxBytes = bytes)
    assert(intercept[ModelException](importOf(wall, maxBytes = bytes - 1)).problem == s"its images take $bytes bytes, the limit is ${bytes - 1}: `maxImageBytes` of ImportSettings, and of ProstorApp")
    assert(intercept[ModelException](importOf(wall, compress = false, maxBytes = 8000)).problem.contains("8192 bytes"))
  }

  test("a spoilt file is refused with its material") {
    val cut = TestModels.texture(EncodedImage("road.dds", DdsBytes.of(colors).take(500)))
    for (compress <- Vector(true, false)) {
      val refused = intercept[ModelException](importOf(Material("asphalt", baseColorMap = cut), compress))
      assert(refused.place == "material 'asphalt'" && refused.problem.startsWith("image 'road.dds' is not a DDS file that is read here: level 0 ends at"))
    }
  }

  test("leaves are measured by the alpha of blocks, of a file and in memory") {
    val material = Material("leaves", MaterialState.CutOut(0.5))
    val shown = {
      val square = MeshShapes.terrain(cells = 16, 0, 0, side = 1, (_, _) => 0.0)
      ShownTriangles(square, square.indices)
    }
    for (texture <- Vector(file("quarter", quarterThere), TestModels.texture(quarterThere))) {
      val share = CutOutMasks().shareOf(material.copy(baseColorMap = texture), shown)
      assert(Math.abs(share - 0.25) < 0.05, share)
    }
  }
}
