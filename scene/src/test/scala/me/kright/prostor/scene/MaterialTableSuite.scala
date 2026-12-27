package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.glsl.{Answer, GlslPiece}
import me.kright.prostor.importer.files.BlockUnpacker
import me.kright.prostor.importer.Pixels
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.{MaterialTable, RecordChanges}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuSampler, GpuStruct, Pad}

import java.lang.foreign.MemorySegment
import java.util.concurrent.{Callable, CyclicBarrier, Executors}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.{Random, Using}

final case class SampledRow(row: MaterialRow, u: Float, v: Float, pad: Pad[8] = Pad()) derives GpuStruct

final case class RowFlags(bits: Int) derives GpuStruct, CanEqual

class MaterialTableSuite extends SceneTablesSuite {
  private def withMaterials[T](body: MaterialTable => T)(using VulkanDevice): T = withScope(scope => body(scope(new MaterialTable(glsl, small))))

  private def rowOf(materials: MaterialTable, entry: SceneMaterial)(using VulkanDevice): MaterialRow = records(materials.rows, entry.number, 1).head

  private def scatter(materials: MaterialTable)(using VulkanDevice): Unit = {
    device.queue.run("test/scatter")(RecordChanges.scatter(_, materials.changes))
  }

  private def textureCount(using VulkanDevice): Int = {
    for (_ <- 0 until 2) device.queue.run("test/empty")(_ => ()).await()
    device.lifetimes.live.count(_.label.startsWith("textures/"))
  }

  private def turned(using VulkanDevice): Material = {
    val random = new Random(1)
    val compressed = device.has(VulkanFeature.TextureCompressionBc)
    Material("road",
      state = MaterialState.CutOut(0.25),
      doubleSided = true,
      baseColor = LinearColor(0.25, 0.5, 0.75),
      opacity = 0.875,
      transmission = 0.125,
      metallic = 0.375,
      roughness = 0.625,
      emission = LinearColor(100, 200, 300),
      baseColorMap = new Texture(TestParts.image(random, "road/base color", 12, 8, if (compressed) TexelFormat.Bc7 else TexelFormat.Rgba8, srgb = true, levels = 4),
        Wrap.Clamp, Wrap.Mirror, smooth = true),
      normalMap = new Texture(TestParts.image(random, "//normals/", 8, 8, if (compressed) TexelFormat.Bc5 else TexelFormat.Rgba8, levels = 2),
        Wrap.Repeat, Wrap.Repeat, smooth = false),
      surfaceMap = TestParts.texture(TestParts.image(random, "", 5, 3)),
      emissionMap = TestParts.texture(TestParts.image(random, "glow", 4, 4, srgb = true, levels = 3)),
      uv = UvTransform(Uv(0.25, -0.5), rotation = 0.7, scale = Uv(3, 5)))
  }

  deviceTest("a row holds the numbers of its material and its textures, whose texels and samplers are those of the maps") {
    withMaterials { materials =>
      materials.add(Material("first"))
      val material = turned
      val row = rowOf(materials, materials.add(material))
      import material.{baseColorMap, emissionMap, normalMap, surfaceMap}
      assert((row.baseColor, row.opacity, row.metallic, row.roughness) == (LinearColor(0.25, 0.5, 0.75), 0.875f, 0.375f, 0.625f))
      assert((row.emission, row.through, row.threshold, row.own) == (LinearColor(100, 200, 300), MaterialRow.ofGlass(0.125), 0.25f, 0))

      val compressed = device.has(VulkanFeature.TextureCompressionBc)
      requireTexture(row.baseColorMap, baseColorMap.nn, if (compressed) VulkanFormat.Bc7Srgb else VulkanFormat.Rgba8Srgb)
      requireTexture(row.normalMap, normalMap.nn, if (compressed) VulkanFormat.Bc5 else VulkanFormat.Rgba8)
      requireTexture(row.surfaceMap, surfaceMap.nn, VulkanFormat.Rgba8)
      requireTexture(row.emissionMap, emissionMap.nn, VulkanFormat.Rgba8Srgb)

      def sampler(filter: VulkanFilter, u: VulkanWrap, v: VulkanWrap, anisotropy: Float): GpuSampler = device.samplers(VulkanSamplerInfo(filter, u, v, anisotropy))

      val plain = sampler(VulkanFilter.Trilinear, VulkanWrap.Repeat, VulkanWrap.Repeat, 16f)
      assert(row.samplers == MaterialRow.samplers(
        baseColor = sampler(VulkanFilter.Trilinear, VulkanWrap.ClampToEdge, VulkanWrap.Mirror, 16f),
        normal = sampler(VulkanFilter.Nearest, VulkanWrap.Repeat, VulkanWrap.Repeat, 1f),
        surface = plain,
        emission = plain))

      for (uv <- Seq(Uv(0, 0), Uv(1, 0), Uv(0, 1), Uv(0.3, -2))) {
        val expected = material.uv(uv)
        val at = Pga3dVector(uv.u, uv.v, 1)
        assert(Math.abs(row.uvX.antiDotI(at) - expected.u) < 1e-5 && Math.abs(row.uvY.antiDotI(at) - expected.v) < 1e-5, s"$uv")
      }
    }
  }

  deviceTest("a shader finds the texel of a map by the row alone, and white where a map is absent") {
    withMaterials { materials =>
      val texels = new TexelImage("four", 2, 2, TexelFormat.Rgba8, srgb = false, ArraySeq(
        StreamMemory.allocate(4, 4).copyFrom(MemorySegment.ofArray(Array[Byte](-1, 0, 0, -1, 0, -1, 0, -1, 0, 0, -1, -1, 0, 0, 0, 0)))))
      val nearest = new Texture(texels, Wrap.Repeat, Wrap.Repeat, smooth = false)
      val mapped = rowOf(materials, materials.add(Material("mapped", baseColorMap = nearest, uv = UvTransform(offset = Uv(0.5, 0)))))
      val plain = rowOf(materials, materials.add(Material("plain")))
      val table = new GlslPiece("table", ArraySeq.empty, VulkanTable.glsl)
      val found = answers[SampledRow](
        ArraySeq(SampledRow(mapped, 0.25f, 0.25f), SampledRow(mapped, 0.75f, 0.25f), SampledRow(mapped, 0.25f, 0.75f), SampledRow(plain, 0.25f, 0.25f)),
        """textureLod(sampler2D(textures[nonuniformEXT(from.row.baseColorMap)], samplers[nonuniformEXT(baseColorSamplerOf(from.row))]),
          |  vec2(dot(from.row.uvX, vec3(from.u, from.v, 1.0)), dot(from.row.uvY, vec3(from.u, from.v, 1.0))), 0.0)""".stripMargin,
        table, MaterialRow.glsl)
      assert(found.map(answer => (answer.x, answer.y, answer.z, answer.w)) == ArraySeq((0f, 1f, 0f, 1f), (1f, 0f, 0f, 1f), (0f, 0f, 0f, 0f), (1f, 1f, 1f, 1f)))
    }
  }

  deviceTest("blocks of BC1 to BC3 are seen as the import unpacks them, to 5 of 255 by the arithmetic of the card, on every level, and colours of sRGB as such") {
    assume(device.has(VulkanFeature.TextureCompressionBc))
    withMaterials { materials =>
      for (format <- ArraySeq(TexelFormat.Bc1, TexelFormat.Bc2, TexelFormat.Bc3)) {
        val image = TestParts.image(new Random(1), "blocks", 16, 12, format, levels = 3)
        val colors = new TexelImage("colours", 16, 12, format, srgb = true, image.levels)
        val row = rowOf(materials, materials.add(Material("wall", surfaceMap = TestParts.texture(image), baseColorMap = TestParts.texture(colors))))
        for (level <- 0 until 3) {
          val (width, height) = (image.levelWidth(level), image.levelHeight(level))
          val expected = BlockUnpacker.unpack(image.levels(level), format, width, height)
          val places = for (y <- ArraySeq.range(0, height); x <- ArraySeq.range(0, width)) yield SampledRow(row, x.toFloat, y.toFloat)
          def texels(map: String): ArraySeq[Answer] = answers[SampledRow](places, 
            s"texelFetch(sampler2D(textures[nonuniformEXT(from.row.$map)], samplers[nonuniformEXT(baseColorSamplerOf(from.row))]), ivec2(from.u, from.v), $level)",
            new GlslPiece("table", ArraySeq.empty, VulkanTable.glsl), MaterialRow.glsl)

          for (((at, number), color) <- places.zip(texels("surfaceMap")).zip(texels("baseColorMap"))) {
            val texel = expected(at.u.toInt, at.v.toInt)
            for ((seen, light, byte) <- Seq((number.x, color.x, Pixels.red(texel)), (number.y, color.y, Pixels.green(texel)), (number.z, color.z, Pixels.blue(texel)))) {
              assert(Math.abs(seen * 255 - byte) < 5.5, s"$format, level $level, ${at.u}, ${at.v}")
              assert(Math.abs(light - Math.pow((seen + 0.055) / 1.055, 2.4)) < 0.01 || seen < 0.05, s"$format, sRGB, level $level, ${at.u}, ${at.v}")
            }
            assert(Math.abs(number.w * 255 - Pixels.alpha(texel)) < 5.5, s"$format, alpha, level $level, ${at.u}, ${at.v}")
          }
        }
      }
    }
  }

  deviceTest("flags tell the state, the sides and the maps; the opacity of an opaque material is 1") {
    withMaterials { materials =>
      val texture = TestParts.texture(TestParts.image(new Random(1), "texture", 4, 4))
      val kinds = ArraySeq(
        Material("plain", opacity = 0.5) -> 0,
        Material("cut out", state = MaterialState.CutOut(0.5)) -> 1,
        Material("blended", state = MaterialState.Blended, opacity = 0.5) -> 2,
        Material("two sides", doubleSided = true) -> 4,
        Material("base", baseColorMap = texture) -> 8,
        Material("normals", normalMap = texture) -> 16,
        Material("surface", surfaceMap = texture) -> 32,
        Material("emission", emissionMap = texture) -> 64)
      val rows = kinds.map((material, _) => rowOf(materials, materials.add(material)))
      val names = MaterialFlag.values.zipWithIndex.map((flag, i) => s"(${flag.glsl}(from) ? ${1 << i} : 0)").mkString(" + ")
      assert(shaded[MaterialRow, RowFlags](rows, s"RowFlags($names)", MaterialRow.glsl) == kinds.map((_, flags) => RowFlags(flags)))
      assert(rows.map(_.opacity).take(3) == ArraySeq(1f, 1f, 0.5f))
    }
  }

  deviceTest("one image in many maps and materials is one texture until the last of them goes") {
    withMaterials { materials =>
      val random = new Random(1)
      val shared = TestParts.image(random, "shared", 4, 4)
      val red = materials.add(Material("red", surfaceMap = TestParts.texture(shared), normalMap = TestParts.texture(shared)))
      val blue = materials.add(Material("blue", surfaceMap = TestParts.texture(shared)))
      val other = materials.add(Material("other", surfaceMap = TestParts.texture(TestParts.image(random, "shared", 4, 4))))
      assert(rowOf(materials, red).surfaceMap == rowOf(materials, blue).surfaceMap && rowOf(materials, red).normalMap == rowOf(materials, blue).surfaceMap)
      assert(rowOf(materials, other).surfaceMap != rowOf(materials, blue).surfaceMap)
      assert(textureCount == 2)
      materials.remove(red)
      assert(textureCount == 2)
      requireTexture(rowOf(materials, blue).surfaceMap, blue.value.surfaceMap.nn, VulkanFormat.Rgba8)
      materials.remove(blue)
      materials.remove(other)
      assert(textureCount == 0)
    }
  }

  /** the same texels in other memory, as another file gives them */
  private def again(image: TexelImage, content: String | Null): TexelImage =
    new TexelImage(s"other/${image.name}", image.width, image.height, image.format, image.srgb, image.levels.map(StreamMemory.copy), content)

  deviceTest("images of two files with one name of their content are one texture, whichever goes first; without a name they are two") {
    withMaterials { materials =>
      val plain = TestParts.image(new Random(1), "stone", 8, 8, levels = 4)

      def add(content: String | Null): SceneMaterial = materials.add(Material("stone", surfaceMap = TestParts.texture(again(plain, content))))

      for (isFirstToGo <- ArraySeq(true, false)) {
        val (one, two) = (add("stone"), add("stone"))
        assert(textureCount == 1 && rowOf(materials, one).surfaceMap == rowOf(materials, two).surfaceMap)
        val (gone, left) = if (isFirstToGo) (one, two) else (two, one)
        materials.remove(gone)
        assert(textureCount == 1)
        requireTexture(rowOf(materials, left).surfaceMap, left.value.surfaceMap.nn, VulkanFormat.Rgba8)
        val third = add("stone")
        assert(textureCount == 1)
        materials.remove(left)
        materials.remove(third)
        assert(textureCount == 0)
      }
      val others = ArraySeq(add("stone"), add("wood"), add(null), add(null))
      assert(textureCount == 4)
      others.foreach(materials.remove)
      assert(textureCount == 0)
    }
  }

  deviceTest("threads that bring one image at once and take it away get one texture, and the last leaves none") {
    withMaterials { materials =>
      val plain = TestParts.image(new Random(1), "stone", 64, 64, levels = 7)
      Using.resource(Executors.newFixedThreadPool(8)) { threads =>
        for (_ <- 0 until 20) {
          val start = new CyclicBarrier(8)
          val adding = ArraySeq.fill(8)((() => {
            start.await()
            materials.add(Material("stone", surfaceMap = TestParts.texture(again(plain, "stone"))))
          }): Callable[SceneMaterial])
          val added = threads.invokeAll(adding.asJava).asScala.map(_.get).to(ArraySeq)
          assert(added.map(rowOf(materials, _).surfaceMap).distinct.size == 1 && textureCount == 1)
          val removing = added.map(entry => (() => materials.remove(entry)): Callable[Unit])
          threads.invokeAll(removing.asJava).forEach(_.get)
          assert(textureCount == 0)
        }
      }
    }
  }

  deviceTest("a changed material changes its row and its textures") {
    withMaterials { materials =>
      val random = new Random(1)
      val shared = TestParts.texture(TestParts.image(random, "shared", 4, 4))
      val left = TestParts.texture(TestParts.image(random, "left", 4, 4))
      val neighbour = materials.add(Material("neighbour"))
      val before = Material("paint", baseColorMap = shared, surfaceMap = left)
      val entry = materials.add(before)
      val untouched = rowOf(materials, neighbour)

      val after = before.copy(roughness = 0.125, surfaceMap = null, normalMap = shared)
      materials.change(entry, after)
      assert(entry.value == after)
      scatter(materials)
      val row = rowOf(materials, entry)
      assert(row.roughness == 0.125f && row.normalMap == row.baseColorMap && imageOf(row.surfaceMap).label == "scene/white")
      assert(textureCount == 1 && rowOf(materials, neighbour) == untouched)
    }
  }

  deviceTest("a change that is refused changes nothing; one that waits does not reach the next owner of the row") {
    withMaterials { materials =>
      val random = new Random(1)
      val entry = materials.add(Material("paint", baseColorMap = TestParts.texture(TestParts.image(random, "old", 4, 4))))
      val before = rowOf(materials, entry)
      val fresh = TestParts.texture(TestParts.image(random, "fresh", 4, 4))
      intercept[IllegalArgumentException](materials.change(entry, entry.value.copy(baseColorMap = fresh, occlusionMap = fresh)))
      intercept[IllegalArgumentException](materials.change(entry, entry.value.copy(baseColorMap = fresh, normalMap = fresh, normalScale = 2)))
      scatter(materials)
      assert(rowOf(materials, entry) == before && textureCount == 1)

      materials.change(entry, Material("grey", roughness = 0.75))
      val unwanted = device.queue.record("test/unwanted")(RecordChanges.scatter(_, materials.changes))
      materials.remove(entry)
      unwanted.close()
      assert(textureCount == 0)
      val next = materials.add(Material("next", roughness = 0.25))
      assert(next.number == entry.number)
      assert(intercept[IllegalStateException](materials.change(entry, Material("late"))).getMessage == "material 'grey' is changed, and its model is closed")
      scatter(materials)
      assert(rowOf(materials, next).roughness == 0.25f)
    }
  }

  deviceTest("what is not prepared is refused by the name of the material and what to do, and leaves nothing behind") {
    withMaterials { materials =>
      val random = new Random(1)
      val texture = TestParts.texture(TestParts.image(random, "texture", 4, 4))

      def refusal(material: Material): String = intercept[IllegalArgumentException](materials.add(material)).getMessage.nn

      assert(refusal(Material("road", baseColorMap = texture, surfaceMap = TestParts.texture(new EncodedImage("road.png", Array.empty[Byte])))) ==
        "material 'road': its surfaceMap 'road.png' is not prepared: ModelImport.prepare of prostor-import comes before a scene")
      assert(refusal(Material("road", occlusionMap = texture)) == "material 'road': it has an occlusionMap: prostor-import packs it into the surfaceMap")
      assert(refusal(Material("road", normalMap = texture, normalScale = 2)) ==
        "material 'road': its normalScale is 2.0: a prepared normal map has it in its texels")
      assert(textureCount == 0 && materials.numbers.taken == 0)
    }
  }
}


class MaterialTableWithoutBcSuite extends SceneTablesSuite {
  override protected def needs: VulkanNeeds = VulkanNeeds(without = Set(VulkanFeature.TextureCompressionBc))

  deviceTest("a compressed image is refused with what to do on a device without such") {
    withScope { scope =>
      val materials = scope(new MaterialTable(glsl, small))
      val image = TestParts.image(new Random(1), "road", 4, 4, TexelFormat.Bc7)
      val refused = intercept[IllegalArgumentException](materials.add(Material("road", baseColorMap = TestParts.texture(image))))
      assert(refused.getMessage == s"image 'road' is Bc7 and $device has no such images: ModelImport.prepare takes `ImportSettings(compress = false)` for it")
      assert(materials.numbers.taken == 0)
    }
  }
}
