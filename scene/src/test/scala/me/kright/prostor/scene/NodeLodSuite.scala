package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** [[Scene.lod]]: a node says how the versions of what stands there are chosen. */
class NodeLodSuite extends SceneSuite {
  private val eye = Pga3dPoint(0, 0, 0)
  private val viewpoint = looking(eye, 200, 200)

  private def explained(scene: Scene, node: SceneNode, stand: Int = 0)(using VulkanDevice): PartExplanation = withPicture(viewpoint) { picture =>
    scene.prepare(picture.colorOverDepth.targets)
    scene.explain(viewpoint, picture, node, stand).parts(0)
  }

  deviceTest("a thing gives way to what is behind it by samples over the last share of its distance, and from there on it is not drawn") {
    withScene(dark, new OneVersion(0)) { scene =>
      val wall = TestShapes.wall(1)
      val radius = wall.sphere.r
      val shown = scene.add(scene.load(Model(wall, glowing("wall"))), ahead(10))
      scene.lod(shown, NodeLod(end = 100, band = 0.2))
      val view = looking(eye, 64, 64, fovY = 0.002)
      for (samples <- ArraySeq(1, 4); eighth <- -1 to 8) {
        scene.move(shown, ahead(80 + 20 * (eighth + 0.5) / 8 + radius))
        val seen = drawn(scene, view, samples)
        val gone = Math.floor(Math.clamp(eighth.toLong, 0, 8) * samples / 8.0 + 0.5) / samples
        assert(seen.all.forall((x, y) => Math.abs(seen.nits(x, y).r / glow - (1 - gone)) < 1e-3), s"$samples samples, $eighth eighths")
      }

      scene.lod(shown, NodeLod(end = 100, band = 0))
      for ((away, share) <- ArraySeq(99.9 -> 1.0, 100.1 -> 0.0)) {
        scene.move(shown, ahead(away + radius))
        val seen = drawn(scene, view)
        assert(seen.all.forall((x, y) => Math.abs(seen.nits(x, y).r / glow - share) < 1e-3), s"at once at $away m")
      }
      scene.lod(shown, null)
      assert(drawn(scene, view).nits(32, 32).r > 0.99 * glow)
    }
  }

  deviceTest("glass and a marking end too, glass at once in the middle of the band") {
    withScene(dark, new OneVersion(0)) { scene =>
      val materials = ArraySeq(glowing("glass", MaterialState.Blended), glowing("marking", MaterialState.Marking()))
      for (material <- materials) {
        val wall = TestShapes.wall(1)
        val shown = scene.add(scene.load(Model(wall, material)), ahead(10))
        scene.lod(shown, NodeLod(end = 100, band = 0.2))
        val seen = ArraySeq(50, 88, 92, 101).map { away =>
          scene.move(shown, ahead(away + wall.sphere.r))
          drawn(scene, looking(eye, 32, 32, fovY = 0.002)).nits(16, 16).r / glow
        }
        assert(seen(0) > 0.99 && seen(3) == 0 && (if (material eq materials(0)) seen(1) > 0.99 && seen(2) == 0 else seen(1) < 0.8 && seen(2) < 0.5), s"$material: $seen")
        scene.remove(shown)
      }
    }
  }

  deviceTest("with twice the detail each version stays up to twice the distance, as if the rule allowed half of the pixels") {
    val rule = new LodByError(pixels = 1)
    withScene(daylight, rule) { scene =>
      val places = FlatArray.from(ArraySeq.tabulate(24)(i => ahead(2 * Math.pow(1.4, i))))
      val trees = scene.add(scene.load(SwitchShapes.tree()), places)
      def versions(pixels: Double, own: NodeLod | Null): ArraySeq[(Int, Int)] = {
        rule.pixels = pixels
        scene.lod(trees, own)
        ArraySeq.tabulate(places.size)(explained(scene, trees, _).version.nn).map(version => (version.version, version.eighths))
      }

      val plain = versions(pixels = 1, own = null)
      assert(plain.distinct.size > 2)
      for (detail <- ArraySeq(0.25, 2.0, 8.0)) {
        val own = versions(pixels = 1, NodeLod(detail))
        assert(own == versions(pixels = 1 / detail, own = null) && own != plain, s"the detail $detail")
      }
      scene.lod(trees, NodeLod(detail = 2))
      rule.pixels = 1
      assert(explained(scene, trees).toString.contains(s"chosen by the distance with the detail 2.00 of $trees"))
    }
  }

  deviceTest("with distances of its own a node shows its versions from them on, whatever the rule says; the detail is a factor on them, and what is too much for a mesh is left") {
    val rule = new LodByError(pixels = 1)
    withScene(daylight, rule) { scene =>
      val rock = SwitchShapes.rock()
      val versions = rock.root.parts(0).mesh.lods.size
      val ball = rock.root.parts(0).mesh.sphere
      val shown = scene.add(scene.load(rock), ahead(20))
      def versionAt(away: Double): (Int, Int) = {
        scene.move(shown, Placement.at(-ball.center.x, -ball.center.y, away + ball.r - ball.center.z))
        val found = explained(scene, shown).version.nn
        (found.version, found.eighths)
      }

      assert(versions > 2)
      for (pixels <- ArraySeq(0.01, 100.0)) {
        rule.pixels = pixels
        scene.lod(shown, NodeLod(band = 0.5, distances = ArraySeq(40, 60)))
        assert(ArraySeq(19, 31, 36, 41, 51, 56, 61, 500).map(versionAt(_)) == ArraySeq((0, 0), (0, 4), (0, 6), (1, 0), (1, 4), (1, 6), (2, 0), (2, 0)), s"$pixels pixels")
        scene.lod(shown, NodeLod(detail = 2, band = 0, distances = ArraySeq(40, 60)))
        assert(ArraySeq(79, 81, 119, 121).map(versionAt(_)) == ArraySeq((0, 0), (1, 0), (1, 0), (2, 0)), s"$pixels pixels, twice the detail")
      }
      scene.lod(shown, NodeLod(distances = ArraySeq(10, 20, 30, 40)))
      assert(versionAt(1000) == (Math.min(4, versions - 1), 0))
      assert(explained(scene, shown).toString.contains(s"chosen by the distances of $shown: 10.0 m, 20.0 m, 30.0 m, 40.0 m"), explained(scene, shown))
    }
  }

  deviceTest("the nearest node above that has numbers holds, for what comes under it later too, and it is told why a thing is not drawn") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      val model = scene.load(Model(TestShapes.wall(1), Material("paint")))
      val village = scene.add(Placement.id, name = "village")
      val before = scene.add(model, ahead(50), under = village)
      assert(!scene.tables.objects.hasLods && explained(scene, before).isDrawn)
      scene.lod(village, NodeLod(end = 40))
      val later = scene.add(model, ahead(50, x = 1), under = village)
      val apart = scene.add(model, ahead(50, x = -1))
      assert(!explained(scene, before).isDrawn && !explained(scene, later).isDrawn && explained(scene, apart).isDrawn)
      assert(explained(scene, later).views(0).verdict == ViewVerdict.Ended(village, end = 40) && explained(scene, later).version == null)
      assert(explained(scene, later).toString.contains("not drawn: by `lod` of village it ends at 40.0 m"), explained(scene, later))

      withPicture(viewpoint) { picture =>
        val counts = Using.resource(scene.count(viewpoint, picture))(_.await()).displays(0)
        assert(counts.ended == 2 && counts.objects == 1 && counts.toString.contains("2 past their end"), counts)
      }

      scene.lod(later, NodeLod(end = 60))
      assert(!explained(scene, before).isDrawn && explained(scene, later).isDrawn)
      scene.lod(later, null)
      scene.lod(village, null)
      assert(explained(scene, before).isDrawn && explained(scene, later).isDrawn)
      scene.remove(before)
      assert(intercept[IllegalStateException](scene.lod(before, NodeLod())).getMessage.nn.contains("village"))
    }
  }

  test("numbers that make no sense are refused") {
    for (wrong <- ArraySeq(() => NodeLod(detail = 0), () => NodeLod(detail = Double.NaN), () => NodeLod(end = 0), () => NodeLod(end = Double.NaN), () => NodeLod(begin = -1), () => NodeLod(begin = 5, end = 5), () => NodeLod(begin = Double.PositiveInfinity), () => NodeLod(band = 1.1), () => NodeLod(distances = ArraySeq(2, 2)),
      () => NodeLod(distances = ArraySeq(0)), () => NodeLod(distances = ArraySeq(1, 2, 3, 4, 5)))) {
      intercept[IllegalArgumentException](wrong())
    }
  }
}
