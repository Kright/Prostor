package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{HdrTestPixels, TestCameras, Viewpoint}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.importer.{ImportSettings, MeshShapes, ModelImport}
import me.kright.prostor.model.*
import me.kright.prostor.scene.cull.ErrorBound
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice, VulkanFeature}

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** the version grows by one over so many metres */
final class VersionByDistance(metres: Double) extends LodRule[ErrorBound] {
  override val own: GpuStruct[ErrorBound] = GpuStruct[ErrorBound]
  override val glsl: GlslPiece = new GlslPiece("version_by_distance", ArraySeq.empty,
    "float version(LodObject object, ErrorBound own) { return object.distance / own.pixels; }", LodRule.glsl)

  override def write(list: VulkanCommandList): GpuAddress[ErrorBound] = list.write(ErrorBound(metres.toFloat, 0))
}


/** Two versions of an object share the samples of each pixel. */
class SwitchSuite extends SceneSuite {
  private val eye = Pga3dPoint(0, 0, 0)
  private val types = ArraySeq(TestTypes.colored, TestTypes.waving)

  /** red as the first version, green and `behind` it as the second */
  private def twoWalls(side: Double, behind: Double): Mesh = {
    val wall = TestShapes.wall(side, cells = 40)
    val vertices = wall.positions.size
    val mesh = MeshShapes.joined(wall, wall)
    val colors = ColorStream.allocate(2 * vertices)
    for (i <- 0 until vertices) {
      mesh.positions(vertices + i) = Pga3dPoint(wall.positions.x(i), wall.positions.y(i), behind)
      colors.set(i, LinearColor(1, 0, 0), alpha = 1)
      colors.set(vertices + i, LinearColor(0, 1, 0), alpha = 1)
    }
    val indices = wall.indices.size
    new Mesh("two walls", mesh.positions, mesh.surface, hasTangents = false, colors, mesh.indices, ArraySeq(MeshLod(0, indices, 0), MeshLod(indices, indices, 0.5)))
  }

  /** of so many a pixel, that the second version has */
  private def ofSecond(eighths: Int, samples: Int): Int = Math.floor(eighths * samples / 8.0 + 0.5).toInt

  private def colored(slot: MaterialType[?], state: MaterialState): Material = {
    Material(s"$slot $state", state, baseColor = LinearColor.black, slot = MaterialSlot(slot.name, Map("metres" -> 0.3), Map.empty))
  }

  for (samples <- ArraySeq(1, 2, 4, 8)) {
    deviceTest(s"every sample is of one version in the depth and in the colour, for any share, whichever is nearer, $samples samples a pixel") {
      if ((device.physical.passSamples & samples) == 0) cancel(s"$device does not draw with $samples samples")
      val rule = new OneVersion(0)
      withScene(dark, rule, types*) { scene =>
        val viewpoint = looking(eye, 48, 32)
        for (materialType <- types; state <- ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5)); behind <- ArraySeq(1.0, 0.0, -1.0)) {
          val model = scene.load(Model(twoWalls(side = 60, behind), colored(materialType, state)))
          // the nearest is the last one of its command
          val walls = scene.add(model, FlatArray.from(ArraySeq(24, 21, 18, 15).map(ahead(_))))
          for (eighths <- 0 to 8) {
            rule.wanted = eighths / 8.0
            val seen = drawn(scene, viewpoint, samples)
            val green = ofSecond(eighths, samples) / samples.toDouble
            for ((x, y) <- seen.all) {
              val nits = seen.nits(x, y)
              assert(Math.abs(nits.g / glow - green) < 1e-3 && Math.abs(nits.r / glow - (1 - green)) < 1e-3,
                s"$materialType, $state, the second $behind m behind, $eighths eighths, at $x, $y: $nits")
            }
          }
          scene.remove(walls)
          model.close()
        }
      }
    }
  }

  deviceTest("neighbours of one command switch each by its own share") {
    withScene(dark, new VersionByDistance(100), types*) { scene =>
      val model = scene.load(Model(twoWalls(side = 1, behind = 0), colored(TestTypes.colored, MaterialState.Opaque)))
      val radius = model.model.root.parts.head.mesh.sphere.r
      val shares = ArraySeq.tabulate(8)(i => (i + 0.5) / 8)
      val at = shares.zipWithIndex.map { (share, i) =>
        val away = 100 * share + radius
        val x = 0.08 * (i - 3.5)
        Pga3dPoint(x * away / Math.sqrt(1 + x * x), 0, away / Math.sqrt(1 + x * x))
      }
      scene.add(model, FlatArray.from(at.map(place => TestScenes.at(place.x, place.y, place.z, scale = 1))))
      val viewpoint = looking(eye, 1200, 400)
      val seen = drawn(scene, viewpoint)
      for ((place, i) <- at.zipWithIndex) {
        val pixel = pixelOf(seen, viewpoint, place)
        assert(Math.abs(seen.nits(pixel.x, pixel.y).g / glow - ofSecond(i, samples = 4) / 4.0) < 1e-3, s"$i eighths: ${seen.nits(pixel.x, pixel.y)}")
      }
    }
  }

  deviceTest("a cut-out whose two versions are alike is the same for any share: its edges neither thicken nor tear") {
    val rule = new OneVersion(0)
    withScene(dark, rule) { scene =>
      val alpha = RawImage("waves", 64, 64) { (x, y) =>
        val value = 0.5 + 0.25 * Math.sin(2 * Math.PI * x / 64) + 0.25 * Math.cos(2 * Math.PI * y / 32)
        Math.round(255 * value).toInt << 24 | 0xffffff
      }
      val holes = glowing("holes", MaterialState.CutOut(0.5)).copy(baseColorMap = TestParts.texture(alpha))
      val wall = TestShapes.wall(20, tiles = 5)
      val alike = MeshShapes.withLods(wall, MeshLod(0, wall.indices.size, 0), MeshLod(0, wall.indices.size, 0.5))
      val prepared = ModelImport.prepare(Model(TestShapes.wall(1), holes), _.run(), ImportSettings(compress = device.has(VulkanFeature.TextureCompressionBc)))
      scene.add(scene.load(Model(alike, prepared.root.parts.head.material)), ahead(15))
      val plain = drawn(scene, looking(eye, 256, 256))
      val onEdge = plain.all.count((x, y) => plain.nits(x, y).r > 0.1 * glow && plain.nits(x, y).r < 0.9 * glow)
      assert(onEdge > 2000)
      for (eighths <- 1 to 8) {
        rule.wanted = eighths / 8.0
        val seen = drawn(scene, looking(eye, 256, 256))
        val worst = seen.all.map((x, y) => Math.abs(seen.nits(x, y).r - plain.nits(x, y).r) / glow).max
        assert(worst < 1e-3, s"$eighths eighths")
      }
    }
  }

  deviceTest("rocks and trees in the middle of their switches are what lists for each share make of them, whose pipelines keep the other samples") {
    val rule = new SomeSwitching
    withScene(daylight, rule) { scene =>
      val random = new Random(1)
      for (model <- ArraySeq(SwitchShapes.rock(), SwitchShapes.tree())) {
        val places = FlatArray.from(ArraySeq.fill(300)(TestScenes.at(random.between(-60.0, 60.0), random.between(-20.0, 10.0), random.between(5.0, 200.0))))
        val nodes = scene.add(scene.load(model), places)
        // of a cut-out those lists cannot share what is covered, only the whole of a pixel
        if (model.root.name == "tree") scene.show(nodes.node("crown"), isShown = false)
      }
      val viewpoint = looking(eye, 640, 400)
      withPicture(viewpoint) { picture =>
        withScope { scope =>
          for (share <- ArraySeq(0.3, 1.0)) {
            rule.share = share
            var readback: CulledReadback | Null = null
            device.queue.run("test/shared") { list =>
              val seen = scene.select(list, viewpoint)
              val draws = scene.prepass(list, seen, picture)
              readback = new CulledReadback(scope, list, seen, draws, CullView.ofDisplays(viewpoint))
              scene.opaque(list, draws)
              picture.resolve(list)
            }
            val shared = HdrTestPixels.of(picture)
            val culled = readback.nn.await()
            assert(culled.rows.filter(_.isSwitching).flatMap(_.shown(device.has(VulkanFeature.DrawIndirectCount))).map(_.instanceCount).sum > 50)
            val masked = scope(new MaskedDraws(scene.pipelines, scene.tables.objects.buckets, culled, picture.colorOverDepth.targets))
            device.queue.run("test/masked") { list =>
              masked.draw(list, scene.select(list, viewpoint), scene.culler, picture)
              picture.resolve(list)
            }
            requireEqual(shared, HdrTestPixels.of(picture), s"$share of them switch")
          }
        }
      }
    }
  }

  private def pixelOf(seen: HdrTestPixels, viewpoint: Viewpoint, place: Pga3dPoint): (x: Int, y: Int) = {
    val at = TestCameras.pictured(viewpoint.groups(0).cameras(0), place)
    ((at.x * seen.width).toInt, (at.y * seen.height).toInt)
  }
}
