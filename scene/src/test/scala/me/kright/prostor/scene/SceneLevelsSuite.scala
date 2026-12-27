package me.kright.prostor.scene

import me.kright.prostor.view.{HdrPicture, HdrTestPixels}
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Versions of meshes and levels of images that come and go under loaded models, against models that are loaded so. */
class SceneLevelsSuite extends SceneSuite {
  private val viewpoint = looking(TestScenes.at(0, 0, 0).pose.origin, 320, 120)
  private val balls = ArraySeq(LeveledShapes.ball(), LeveledShapes.ball(LinearColor(0.9, 0.5, 0.2)))
  private val images = {
    val random = new Random(1)
    ArraySeq.tabulate(2) { i =>
      val image = TestParts.image(random, s"noise $i", 64, 64, srgb = i == 0, levels = 7)
      new TexelImage(image.name, image.width, image.height, image.format, image.srgb, image.levels, content = s"noise $i")
    }
  }
  private val states = ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5), MaterialState.Blended)

  /** a row of all kinds, half of it farther away; the meshes and images from these levels on */
  private def row(first: Int): (model: Model, meshes: ArraySeq[Mesh]) = {
    val meshes = balls.map(LeveledShapes.from(first, _))
    val maps = images.map(image => TestParts.texture(LeveledShapes.from(first, image)))
    val nodes = for ((mesh, i) <- meshes.zipWithIndex; (state, k) <- states.zipWithIndex; far <- ArraySeq(8, 30)) yield {
      val material = Material(s"$state", state, baseColorMap = maps(0), surfaceMap = maps(1), roughness = 0.6, opacity = 0.8)
      Node(s"$i $k $far", ahead(far, x = 2.2 * (2 * k + i) * far / 12 - 5.5 * far / 12, y = if (far == 8) -0.6 else 2), ArraySeq(MeshPart(mesh, material)), ArraySeq.empty)
    }
    (new Model(Node("row", Placement.id, ArraySeq.empty, nodes), ArraySeq.empty), meshes)
  }

  private def levelsOf(scene: Scene, model: SceneModel, meshes: ArraySeq[Mesh], first: Int): SceneLevels =
    scene.loadLevels(model, meshes.zip(balls).map((of, whole) => (of = of, now = LeveledShapes.from(first, whole))), images.map(LeveledShapes.from(first, _)))

  private def loadedAt(first: Int, lods: LodRule[?])(change: (Scene, SceneModel, SceneNode) => Unit = (_, _, _) => ())(using VulkanDevice): HdrTestPixels =
    withScene(daylight, lods) { scene =>
      val model = scene.load(row(first).model)
      change(scene, model, scene.add(model, Placement.id))
      drawn(scene, viewpoint)
    }

  private def passFrames(using VulkanDevice): Unit = {
    for (_ <- 0 until 3) device.queue.run("test/empty")(_ => ()).await()
    device.queue.flush()
  }

  for ((name, lods) <- ArraySeq[(String, LodRule[?])]("the finest there is" -> new OneVersion(0), "by the error" -> new LodByError(pixels = 1), "between two" -> new OneVersion(1.5))) {
    deviceTest(s"a model that gets finer and coarser is at each step drawn as one that is loaded so, bit for bit, versions $name") {
      withScene(daylight, lods) { scene =>
        val beginning = row(first = 3)
        val model = scene.load(beginning.model)
        scene.add(model, Placement.id)
        var before = drawn(scene, viewpoint)
        requireEqual(before, loadedAt(3, lods)(), "loaded coarse")
        for (first <- ArraySeq(1, 0, 2, 3, 0)) {
          val levels = levelsOf(scene, model, beginning.meshes, first)
          requireEqual(drawn(scene, viewpoint), before, "copied and not drawn")
          scene.change(levels)
          val after = drawn(scene, viewpoint)
          requireEqual(after, loadedAt(first, lods)(), s"from $first on")
          assert(differing(after, before).size > 100)
          before = after
        }
      }
    }
  }

  deviceTest("all that is given up comes back: the ranges, the images and the numbers of versions, of a model that is closed coarse, fine or while levels are ready") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val first = scene.load(row(first = 0).model)
      scene.add(first, Placement.id)
      drawn(scene, viewpoint)
      first.close()
      drawn(scene, viewpoint)
      passFrames
      val geometry = scene.tables.geometry
      val (empty, live) = (geometry.taken, device.lifetimes.live.size)
      for (last <- ArraySeq(0, 3); isReady <- ArraySeq(true, false)) {
        val beginning = row(first = 2)
        val model = scene.load(beginning.model)
        val atFirst = geometry.taken
        scene.add(model, Placement.id)
        for (first <- ArraySeq(0, 1, last)) {
          scene.change(levelsOf(scene, model, beginning.meshes, first))
          drawn(scene, viewpoint)
        }
        levelsOf(scene, model, beginning.meshes, first = 2).close()
        val unshown = if (isReady) levelsOf(scene, model, beginning.meshes, first = 1) else null
        passFrames
        if (!isReady && last == 3) assert(geometry.taken.vertices < atFirst.vertices)
        model.close()
        if (unshown != null) scene.change(unshown)
        drawn(scene, viewpoint)
        passFrames
        assert(geometry.taken == empty && geometry.returning == GeometrySize.zero && device.lifetimes.live.size == live, s"last $last, ready $isReady")
      }
    }
  }

  deviceTest("a model that is moved, hidden, shown and painted while its levels are on their way is drawn with them as it stands then") {
    def change(scene: Scene, model: SceneModel, root: SceneNode): Unit = {
      scene.move(root, TestScenes.at(0.7, 0.2, 1))
      scene.show(root.node("0 0 8"), isShown = false)
      val material = model.materials(1)
      scene.change(material, material.value.copy(baseColor = LinearColor(1, 0.2, 0.1), roughness = 0.3))
    }

    withScene(daylight, new OneVersion(0)) { scene =>
      val beginning = row(first = 3)
      val model = scene.load(beginning.model)
      val root = scene.add(model, Placement.id)
      drawn(scene, viewpoint)
      val levels = levelsOf(scene, model, beginning.meshes, first = 0)
      change(scene, model, root)
      requireEqual(drawn(scene, viewpoint), loadedAt(3, new OneVersion(0))(change), "before")
      scene.change(levels)
      requireEqual(drawn(scene, viewpoint), loadedAt(0, new OneVersion(0))(change), "after")
      scene.show(root.node("0 0 8"), isShown = true)
      val material = model.materials(1)
      scene.change(material, material.value.copy(baseColorMap = null))
      scene.change(levelsOf(scene, model, beginning.meshes, first = 2))
      scene.change(material, material.value.copy(baseColorMap = model.materials(0).value.baseColorMap))
      requireEqual(drawn(scene, viewpoint), loadedAt(2, new OneVersion(0)) { (scene, model, root) =>
        change(scene, model, root)
        scene.show(root.node("0 0 8"), isShown = true)
      }, "a map that was away while its levels changed")
    }
  }

  deviceTest("a frame that is given up after its select loses nothing, and one in flight shows what was there at its select") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val beginning = row(first = 3)
      val model = scene.load(beginning.model)
      scene.add(model, Placement.id)
      val before = drawn(scene, viewpoint)
      scene.change(levelsOf(scene, model, beginning.meshes, first = 0))
      device.queue.record("test/given up")(scene.select(_, viewpoint)).close()
      val fine = drawn(scene, viewpoint)
      requireEqual(fine, loadedAt(0, new OneVersion(0))(), "after a frame that was given up")
      withPicture(viewpoint) { picture =>
        withScope(scope => scope(new VulkanTestGate).holding {
          device.queue.run("test/scene")(draw(_, scene, viewpoint, picture))
          scene.change(levelsOf(scene, model, beginning.meshes, first = 3))
          device.queue.flush()
        })
        requireEqual(HdrTestPixels.of(picture), fine, "in flight")
      }
      requireEqual(drawn(scene, viewpoint), before, "coarse again")
    }
  }

  deviceTest("levels that were shown and never drawn before their model was closed leave no record to the mesh that gets its numbers") {
    withScene(daylight, new OneVersion(0)) { scene =>
      drawn(scene, viewpoint)
      passFrames
      val beginning = row(first = 3)
      val model = scene.load(beginning.model)
      scene.add(model, Placement.id)
      val numbers = model.materials.map(_.number)
      val firstVersion = model.pooled(beginning.meshes(0)).firstVersion
      scene.change(levelsOf(scene, model, beginning.meshes, first = 0))
      model.close()
      passFrames
      val heir = row(first = 1)
      val next = scene.load(heir.model)
      assert(next.pooled(heir.meshes(0)).firstVersion == firstVersion && next.materials.map(_.number) == numbers)
      scene.add(next, Placement.id)
      requireEqual(drawn(scene, viewpoint), loadedAt(1, new OneVersion(0))(), "the heir")
    }
  }

  deviceTest("an image that two models draw has other levels for the one that asked, and is on the card once for both when they are the same") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val content = images(0).content.nn
      val beginnings = ArraySeq.fill(2)(row(first = 0))
      val models = beginnings.map(it => scene.load(it.model))
      assert(models.forall(_.isShared(content, 7)) && scene.hasImage(content, 7) && !scene.hasImage(content, 5))
      scene.add(models(0), Placement.id)
      val before = drawn(scene, viewpoint)
      scene.change(scene.loadLevels(models(1), ArraySeq.empty, images.map(LeveledShapes.from(2, _))))
      assert(!models.exists(model => model.isShared(content, 7) || model.isShared(content, 5)) && scene.hasImage(content, 5))
      requireEqual(drawn(scene, viewpoint), before, "that of the other")
      scene.change(scene.loadLevels(models(0), ArraySeq.empty, images.map(LeveledShapes.from(2, _))))
      assert(models.forall(_.isShared(content, 5)) && !scene.hasImage(content, 7))
    }
  }

  deviceTest("what does not fit is refused, and what is drawn stays") {
    withScope { scope =>
      val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new OneVersion(0), room = SceneLimits(geometryBytes = 110_000, objects = 64, materials = 64)))
      val beginning = row(first = 3)
      val model = scene.load(beginning.model)
      scene.add(model, Placement.id)
      val before = drawn(scene, viewpoint)
      passFrames
      val taken = scene.tables.geometry.taken
      intercept[SceneLimitException](levelsOf(scene, model, beginning.meshes, first = 0))
      passFrames
      assert(scene.tables.geometry.taken == taken && scene.tables.geometry.returning == GeometrySize.zero && !scene.hasImage(images(0).content.nn, 7))
      requireEqual(drawn(scene, viewpoint), before, "refused")
      scene.change(levelsOf(scene, model, beginning.meshes, first = 1))
      assert(differing(drawn(scene, viewpoint), before).nonEmpty)
    }
  }

  deviceTest("a mistake is refused by name") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val beginning = row(first = 3)
      val model = scene.load(beginning.model)
      val levels = levelsOf(scene, model, beginning.meshes, first = 0)
      scene.change(levels)
      assert(intercept[IllegalStateException](scene.change(levels)).getMessage.contains("drawn already"))
      def refused(meshes: (Mesh, Mesh)*): String = intercept[IllegalArgumentException](scene.loadLevels(model, meshes.map((of, now) => (of = of, now = now)).to(ArraySeq), ArraySeq.empty)).getMessage
      assert(refused(balls(0) -> balls(0)).contains("is not among the meshes"))
      assert(refused(beginning.meshes(0) -> balls(0), beginning.meshes(0) -> balls(0)).contains("is given twice"))
      assert(refused(beginning.meshes(0) -> TestShapes.sphere(rings = 4)).contains("versions"))
      val nameless = TestParts.image(new Random(1), "nameless", 4, 4)
      assert(intercept[IllegalArgumentException](scene.loadLevels(model, ArraySeq.empty, ArraySeq(nameless))).getMessage.contains("nameless"))
      withScene(daylight, new OneVersion(0)) { other =>
        assert(intercept[IllegalArgumentException](other.loadLevels(model, ArraySeq.empty, ArraySeq.empty)).getMessage.contains("another scene"))
      }
    }
  }
}
