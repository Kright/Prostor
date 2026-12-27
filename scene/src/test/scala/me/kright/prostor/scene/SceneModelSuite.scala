package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.SceneTables
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuTexture

import java.lang.foreign.{Arena, MemorySegment}
import java.nio.file.{Files, Path}
import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** The files are those that `tools/models` fetches; without them the tests are cancelled. */
class SceneModelSuite extends SceneTablesSuite {
  private given CanEqual[Mesh, Mesh] = CanEqual.derived

  private def prepared(file: String)(using arena: Arena, device: VulkanDevice): Model = {
    val path = Path.of("../.tools/models").resolve(file)
    if (!Files.exists(path)) cancel(s"there is no $path, run tools/models")
    Using.resource(Arena.ofShared()) { raw =>
      ModelImport.prepare(GltfReader.read(path)(using raw), ForkJoinPool.commonPool, ImportSettings(compress = device.has(VulkanFeature.TextureCompressionBc)))
    }
  }

  private def drawn(model: Model): Seq[MeshPart] = {
    def below(node: Node): Seq[MeshPart] = node.parts ++ node.children.flatMap(below)

    below(model.root).filter(_.use == MeshUse.Drawn)
  }

  /** every vertex, index, version, row and texel */
  private def requireLoaded(tables: SceneTables, root: SceneNode, model: Model)(using VulkanDevice): Unit = {
    val parts = TestParts.withDescendants(root).flatMap(_.parts)
    assert(parts.map(_.mesh.mesh) == drawn(model).map(_.mesh) && parts.map(_.material.value) == drawn(model).map(_.material))
    parts.map(_.mesh).distinct.foreach(requireInPool(tables.geometry, _))
    for (entry <- parts.map(_.material).distinct) {
      val row = records(tables.materials.rows, entry.number, 1).head
      val material = entry.value
      assert((row.baseColor, row.metallic, row.roughness, row.emission) ==
        (rounded(material.baseColor), material.metallic.toFloat, material.roughness.toFloat, rounded(material.emission)), material.name)
      requireMap(row.baseColorMap, material.baseColorMap)
      requireMap(row.normalMap, material.normalMap)
      requireMap(row.surfaceMap, material.surfaceMap)
      requireMap(row.emissionMap, material.emissionMap)
    }
  }

  private def rounded(color: LinearColor): LinearColor = LinearColor(color.r.toFloat, color.g.toFloat, color.b.toFloat)

  private def requireMap(handle: GpuTexture, texture: Texture | Null)(using VulkanDevice): Unit = {
    if (texture == null) assert(imageOf(handle).label == "scene/white")
    else {
      val format = texture.image match {
        case image: TexelImage => (image.format, image.srgb).runtimeChecked match {
          case (TexelFormat.Bc7, true) => VulkanFormat.Bc7Srgb
          case (TexelFormat.Bc7, false) => VulkanFormat.Bc7
          case (TexelFormat.Bc5, _) => VulkanFormat.Bc5
          case (TexelFormat.Rgba8, true) => VulkanFormat.Rgba8Srgb
          case (TexelFormat.Rgba8, false) => VulkanFormat.Rgba8
        }
        case other => fail(s"${other.name} is not prepared")
      }
      requireTexture(handle, texture, format)
    }
  }

  for (file <- ArraySeq("ToyCar/ToyCar.glb", "Lantern/Lantern.glb", "FlightHelmet/FlightHelmet.gltf")) {
    deviceTest(s"$file, loaded by a thread while frames go on, reads back to the last texel") {
      withTables { tables =>
        val model = prepared(file)
        var loaded: SceneModel | Null = null
        val loader = new VulkanTestThread("loader")({
          val made = tables.load(model)
          made.uploaded.await()
          loaded = made
        })
        while (loader.thread.isAlive) update(tables)
        loader.join()
        val root = tables.objects.add(loaded.nn, FlatArray.from(ArraySeq(Placement.id)))
        update(tables)
        requireLoaded(tables, root, model)

        val memory = tables.memory
        info(memory.filter(_.used > 0).map(row => f"${row.label} ${row.used / 1e6}%.2f of ${row.allocated / 1e6}%.2f MB").mkString(", "))
        assert(memory.forall(row => row.used <= row.allocated) && memory.map(_.label).distinct.size == memory.size)
        assert(memory.map(_.label).toSet == device.lifetimes.live.filter(_.allocatedBytes > 0).map(_.label).toSet)
      }
    }
  }

  deviceTest("two models that share a mesh and an image have one of each, and none of what is not drawn; a changed material of one is not seen on the other; the last to close frees them") {
    withTables { tables =>
      val random = new Random(1)
      val (wheel, body) = (TestParts.mesh(random, "wheel"), TestParts.mesh(random, "body"))
      val rubber = TestParts.texture(TestParts.image(random, "rubber", 8, 8, levels = 4))
      val tyre = Material("tyre", surfaceMap = rubber)

      val hull = MeshPart(TestParts.mesh(random, "hull"), Material("steel"), MeshUse.Collision)

      def car(name: String): Model = {
        val parts = ArraySeq(MeshPart(wheel, tyre), MeshPart(body, tyre.copy(roughness = 0.75)), MeshPart(body, tyre.copy()), hull)
        new Model(Node(name, Placement.id, parts, ArraySeq.empty), notes = ArraySeq.empty)
      }

      val (first, second) = (tables.load(car("first")), tables.load(car("second")))
      assert(tables.geometry.vertexNumbers.taken == 100 && tables.materials.numbers.taken == 4)
      assert(device.lifetimes.live.count(_.label == "textures/rubber") == 1)

      val here = FlatArray.from(ArraySeq(Placement.id))
      val (ofFirst, ofSecond) = (tables.objects.add(first, here), tables.objects.add(second, here))
      for (entry <- first.materials) tables.materials.change(entry, entry.value.copy(metallic = 1))
      update(tables)
      requireLoaded(tables, ofSecond, second.model)
      assert(ofFirst.parts.forall(_.material.value.metallic == 1))

      first.close()
      first.close()
      update(tables)
      assert(tables.objects.slots.taken == 3 && !ofFirst.parts.exists(_.isPlaced))
      requireLoaded(tables, ofSecond, second.model)
      assert(intercept[IllegalStateException](tables.objects.add(first, here)).getMessage == "the model 'first' is closed")

      second.close()
      for (_ <- 0 until 2) device.queue.run("test/empty")(tables.update(_)).await()
      assert(tables.geometry.vertexNumbers.taken == 0 && tables.materials.numbers.taken == 0 && tables.objects.slots.taken == 0)
      assert(!device.lifetimes.live.exists(_.label == "textures/rubber"))
    }
  }

  deviceTest("a model of which one part is refused leaves nothing in the tables") {
    withTables { tables =>
      val random = new Random(1)
      val texture = TestParts.texture(TestParts.image(random, "good", 8, 8))
      val broken = Material("broken", baseColorMap = texture, occlusionMap = texture)
      val parts = ArraySeq(MeshPart(TestParts.mesh(random, "a"), Material("good", baseColorMap = texture)), MeshPart(TestParts.mesh(random, "b"), broken))
      intercept[IllegalArgumentException](tables.load(new Model(Node("car", Placement.id, parts, ArraySeq.empty), ArraySeq.empty)))
      for (_ <- 0 until 2) device.queue.run("test/empty")(_ => ()).await()
      assert(tables.geometry.vertexNumbers.taken == 0 && tables.materials.numbers.taken == 0)
      assert(!device.lifetimes.live.exists(_.label == "textures/good"))
    }
  }

  deviceTest("after a load the arena of the model may be closed") {
    withTables { tables =>
      val made = Using.resource(Arena.ofShared()) { ofModel =>
        tables.load(Model(TestParts.mesh(new Random(1), "box")(using ofModel), Material("plain")))
      }
      val copy = TestParts.mesh(new Random(1), "box")
      val root = tables.objects.add(made, FlatArray.from(ArraySeq(Placement.id)))
      update(tables)
      val first = root.parts.head.mesh.firstVertex
      requireSame(bytesOf(tables.geometry.positions.complete(_).slice(first, copy.positions.size)), copy.positions.memory, "positions")
    }
  }
}
