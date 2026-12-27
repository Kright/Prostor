package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.view.{HdrTestPixels, Viewpoint}
import me.kright.prostor.vulkan.{VulkanDevice, VulkanReadback}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuArray
import me.kright.prostor.scene.cull.ChosenVersion

import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** [[NodeLod]]`.begin`, and nodes that are versions of one thing. */
class NodeVersionsSuite extends SceneSuite {
  private val eye = Pga3dPoint(0, 0, 0)
  private val narrow = looking(eye, 32, 32, fovY = 0.002)
  private val wide = looking(eye, 200, 200)
  private val (red, green, blue) = (LinearColor(1, 0, 0), LinearColor(0, 1, 0), LinearColor(0, 0, 1))

  private def wall(name: String, color: LinearColor, side: Double, state: MaterialState = MaterialState.Opaque): Model =
    Model(TestShapes.wall(side, cells = side.toInt), glowing(name, state, color))

  /** the walls of a house, each beside the others by some centimetres */
  private def house(scene: Scene, models: Model*): SceneNode = {
    val house = scene.add(Placement.id, name = "house")
    for ((model, i) <- models.zipWithIndex) scene.add(scene.load(model), Placement.at(0.05 * i, 0.03 * i, 0), under = house)
    house
  }

  private def putAt(scene: Scene, node: SceneNode, distance: Double): Unit = {
    scene.move(node, Placement.id)
    val ball = scene.ballOf(node).nn
    scene.move(node, Placement.at(-ball.center.x, -ball.center.y, distance + ball.r - ball.center.z))
  }

  private def explained(scene: Scene, node: SceneNode)(using VulkanDevice): PartExplanation = withPicture(wide) { picture =>
    scene.prepare(picture.colorOverDepth.targets)
    scene.explain(wide, picture, node).parts(0)
  }

  private def counted(scene: Scene, viewpoint: Viewpoint = wide)(using VulkanDevice): ViewCounts = withPicture(viewpoint) { picture =>
    Using.resource(scene.count(viewpoint, picture))(_.await()).displays(0)
  }

  private def requireShares(seen: HdrTestPixels, shares: ArraySeq[Double], what: String): Unit = {
    val isRight = seen.all.forall { (x, y) =>
      val nits = seen.nits(x, y)
      ArraySeq(nits.r, nits.g, nits.b).zip(shares).forall((found, share) => Math.abs(found / glow - share) < 2e-3)
    }
    assert(isRight, s"$what: ${seen.nits(16, 16)} and not $shares of $glow")
  }

  private def rounded(eighths: Int, samples: Int): Double = Math.floor(eighths * samples / 8.0 + 0.5) / samples

  deviceTest("a thing comes by samples over the last share of its distance, and nearer it is not drawn") {
    withScene(dark, new OneVersion(0)) { scene =>
      val shown = scene.add(scene.load(wall("wall", red, side = 4)), Placement.id)
      for (samples <- ArraySeq(1, 4); eighth <- -1 to 8) {
        scene.lod(shown, NodeLod(begin = 100, end = 200, band = 0.2))
        putAt(scene, shown, 80 + 20 * (eighth + 0.5) / 8)
        requireShares(drawn(scene, narrow, samples), ArraySeq(rounded(Math.clamp(eighth.toLong, 0, 8), samples), 0, 0), s"$samples samples, $eighth eighths")
      }
      scene.lod(shown, NodeLod(begin = 100, end = 101, band = 1))
      for ((away, share) <- ArraySeq(60.0 -> 0.5, 100.01 -> 1.0, 100.51 -> 0.5, 101.1 -> 0.0)) {
        putAt(scene, shown, away)
        requireShares(drawn(scene, narrow), ArraySeq(share, 0, 0), s"a band as wide as all of it, at $away m")
      }
    }
  }

  deviceTest("nodes that are versions of one thing share the samples of each pixel, whatever their meshes, balls and materials: nothing shines through and nothing is drawn twice") {
    withScene(dark, new OneVersion(0)) { scene =>
      val versions = house(scene, wall("near", red, side = 4), wall("middle", green, side = 6, MaterialState.CutOut(0.5)), wall("far", blue, side = 9))
      scene.add(scene.load(Model(TestShapes.wall(400), glowing("behind", color = LinearColor(7, 7, 7)))), ahead(900))
      scene.lod(versions, NodeLod(band = 0.2, distances = ArraySeq(100, 110)))
      for (samples <- ArraySeq(1, 4); eighth <- -1 to 8) {
        val share = rounded(Math.clamp(eighth.toLong, 0, 8), samples)
        for (skips <- ArraySeq(false, true)) {
          scene.skipsCovered = skips
          scene.lod(versions, NodeLod(band = 0.2, distances = ArraySeq(100, 110), childrenAreVersions = true))
          putAt(scene, versions, Math.min(80 + 20 * (eighth + 0.5) / 8, 100.5))
          requireShares(drawn(scene, narrow, samples), ArraySeq(1 - share, share, 0), s"$samples samples, $eighth eighths of the first change")
          putAt(scene, versions, 100 + 10 * (eighth + 0.5) / 8)
          if (eighth >= 0) requireShares(drawn(scene, narrow, samples), ArraySeq(0, 1 - share, share), s"$samples samples, $eighth eighths of the second change, whose band begins at the first")
        }
      }
    }
  }

  deviceTest("glass among versions changes at once in the middle of the band, one is there at each distance") {
    withScene(dark, new OneVersion(0)) { scene =>
      val versions = house(scene, wall("near", red, side = 4, MaterialState.Blended), wall("far", green, side = 4, MaterialState.Blended))
      scene.lod(versions, NodeLod(band = 0.2, distances = ArraySeq(100), childrenAreVersions = true))
      for ((away, shares) <- ArraySeq(50.0 -> ArraySeq(1.0, 0, 0), 89.0 -> ArraySeq(1.0, 0, 0), 91.0 -> ArraySeq(0.0, 1, 0), 300.0 -> ArraySeq(0.0, 1, 0))) {
        putAt(scene, versions, away)
        requireShares(drawn(scene, narrow), shares, s"at $away m")
      }
    }
  }

  deviceTest("the ball is around all versions: it goes with the node, with a version that is moved in it, comes and goes; a version more or less changes who is the last") {
    withScene(dark, new OneVersion(0)) { scene =>
      val versions = house(scene, wall("near", red, side = 4), wall("far", green, side = 6))
      scene.lod(versions, NodeLod(band = 0, distances = ArraySeq(100, 200), childrenAreVersions = true))
      val (near, far) = (versions.children(0), versions.children(1))
      def shown(away: Double): ArraySeq[Boolean] = {
        putAt(scene, versions, away)
        versions.children.map(explained(scene, _).isDrawn)
      }

      def requireBorders(what: String): Unit = {
        for (away <- ArraySeq(10.0, 99.99)) assert(shown(away).take(2) == ArraySeq(true, false), s"$what, at $away m")
        for (away <- ArraySeq(100.01, 199.9)) assert(shown(away).take(2) == ArraySeq(false, true), s"$what, at $away m")
      }

      requireBorders("as they were added")
      assert(shown(5000) == ArraySeq(false, true), "the last one stays")
      scene.move(far, Placement.at(0, 0, 30))
      requireBorders("the far one is 30 m aside")
      scene.move(versions, Placement(Placement.at(0, 0, 0, yaw = 1).pose, scale = 3))
      scene.move(near, Placement.at(1, 2, 3))
      val third = scene.add(scene.load(wall("farthest", blue, side = 8)), Placement.id, under = versions)
      requireBorders("a third one has come")
      assert(shown(200.1) == ArraySeq(false, false, true) && shown(5000) == ArraySeq(false, false, true))
      scene.remove(third)
      requireBorders("it has gone")
      assert(shown(5000) == ArraySeq(false, true))
      scene.remove(near)
      assert(shown(10) == ArraySeq(true) && shown(5000) == ArraySeq(true), "what is left is there at each distance")
      scene.lod(versions, null)
      assert(shown(10) == ArraySeq(true) && scene.tables.objects.slots.taken == 1)
    }
  }

  deviceTest("a thing of versions is removed in the frame in which one below it was moved or has come, and the frames after it go on") {
    withScene(dark, new OneVersion(0)) { scene =>
      val (first, second) = (house(scene, wall("near", red, side = 4), wall("far", green, side = 6)), house(scene, wall("near", red, side = 4), wall("far", green, side = 6)))
      for (versions <- ArraySeq(first, second)) scene.lod(versions, NodeLod(band = 0, distances = ArraySeq(100), childrenAreVersions = true))
      putAt(scene, second, 50)
      chosenIn(scene)

      scene.move(first.children(1), Placement.at(0, 0, 3))
      scene.add(scene.load(wall("farthest", blue, side = 8)), Placement.id, under = first)
      scene.remove(first)
      for (away <- ArraySeq(50.0, 150.0)) {
        putAt(scene, second, away)
        assert(second.children.map(explained(scene, _).isDrawn) == ArraySeq(away < 100, away > 100), s"at $away m")
      }
    }
  }

  deviceTest("a model that stands below its own node of versions too is closed, and all of it is given back") {
    withScene(dark, new OneVersion(0)) { scene =>
      val taken = scene.tables.geometry.taken
      val model = scene.load(wall("near", red, side = 4))
      val versions = scene.add(model, Placement.id)
      scene.lod(versions, NodeLod(band = 0, distances = ArraySeq(100), childrenAreVersions = true))
      scene.add(model, Placement.id, under = versions)
      model.close()
      device.queue.run("test/empty")(scene.select(_, wide))
      val materials = scene.tables.materials.numbers
      assert(scene.roots.isEmpty && scene.tables.objects.slots.taken == 0 && materials.taken == materials.returning)
      assert(scene.tables.geometry.taken - scene.tables.geometry.returning == taken)
    }
  }

  deviceTest("ten thousand houses at all distances: each has all samples of one version or of two that follow each other, at the very borders too") {
    withScene(dark, new OneVersion(0)) { scene =>
      val nodes = ArraySeq("near", "middle", "far").zipWithIndex.map((name, i) => Node(name, Placement.at(0.1 * i, 0, 0.2 * i), wall(name, red, side = 2 + i).root.parts))
      val model = scene.load(new Model(Node("house", children = nodes), notes = ArraySeq.empty))
      val random = new Random(3)
      val distances = ArraySeq(50.0, 120.0)
      val houses = scene.add(model, FlatArray.from(ArraySeq.tabulate(10_000) { i =>
        val away = if (i % 2 == 0) random.between(0.0, 200.0) else distances(random.nextInt(2)) * (1 - 0.3 * random.nextInt(9) / 8) + random.nextInt(9) * 1e-6
        Placement.at(0, 0, away, yaw = random.nextDouble())
      }))
      scene.lod(houses, NodeLod(band = 0.3, distances = distances, childrenAreVersions = true))
      withPicture(wide) { picture =>
        scene.prepare(picture.colorOverDepth.targets)
        for (samples <- ArraySeq(1, 2, 4, 8)) {
          val shares = ArraySeq.tabulate(3)(i => samplesOf(scene, houses.children(i), samples))
          val changing = (0 until houses.standCount).count { stand =>
            val own = shares.map(_(stand))
            assert(own.sum == samples, s"the house $stand has $own of $samples samples")
            assert(own(0) == 0 || own(2) == 0, s"the house $stand has $own")
            own.count(_ > 0) == 2
          }
          info(s"$samples samples: $changing of ${houses.standCount} houses are changing")
          assert(if (samples == 1) changing == 0 else changing > 500)
        }
      }
    }
  }

  /** of a pixel, that the only part of `node` has at each stand */
  private def samplesOf(scene: Scene, node: SceneNode, samples: Int)(using VulkanDevice): ArraySeq[Int] = {
    val chosen = chosenIn(scene)
    val first = node.parts(0).firstSlot
    ArraySeq.tabulate(node.standCount) { stand =>
      val shown = chosen(first + stand).shownWith(samples)
      val ofNext = shown.eighths * samples / 8
      if (shown.isNothing) 0 else if (shown.isBeginning) ofNext else if (shown.isEnding) samples - ofNext else samples
    }
  }

  private def chosenIn(scene: Scene)(using VulkanDevice): GpuArray[ChosenVersion] = withScope { scope =>
    var into: VulkanReadback | Null = null
    device.queue.run("test/chosen") { list =>
      val seen = scene.select(list, wide)
      val part = seen.chosen.buffer.slice(0, seen.objectCount)
      into = scope(new VulkanReadback("test/chosen", part.bytes))
      list.read(part, into.nn)
    }
    GpuArray[ChosenVersion](into.nn.await())
  }

  deviceTest("a question of what is under the mouse meets the version of the displays, and it is told of the other why it is not there") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val versions = house(scene, wall("near", red, side = 4), wall("far", green, side = 6))
      scene.lod(versions, NodeLod(band = 0.2, end = 400, distances = ArraySeq(100), childrenAreVersions = true))
      val (near, far) = (versions.children(0), versions.children(1))
      putAt(scene, versions, 50)
      assert(explained(scene, far).views(0).verdict == ViewVerdict.NotBegun(versions, begin = 100) && explained(scene, far).version == null)
      assert(explained(scene, far).toString.contains("not drawn: by `lod` of house it begins at 100 m"), explained(scene, far))
      assert(explained(scene, near).toString.contains("among the nodes of house, by its distances 100 m"), explained(scene, near))
      assert(scene.pick(wide, 100, 100).await().map(_.node) == ArraySeq(near))
      assert(counted(scene).notBegun == 1 && counted(scene).toString.contains("1 before their begin"), counted(scene))

      putAt(scene, versions, 90.1)
      assert(explained(scene, near).toString.contains("4/8 of its samples are gone") && explained(scene, far).toString.contains("4/8 of its samples are there"), explained(scene, far))
      assert(counted(scene).switching == 2)

      putAt(scene, versions, 150)
      assert(explained(scene, near).views(0).verdict == ViewVerdict.Ended(versions, end = 100))
      assert(scene.pick(wide, 100, 100).await().map(_.node) == ArraySeq(far))
      putAt(scene, versions, 401)
      assert(explained(scene, far).views(0).verdict == ViewVerdict.Ended(versions, end = 400))
      assert(counted(scene).ended == 2)
    }
  }

  deviceTest("what is said below a version holds within its distances; a version more than distances is told of; versions of versions are refused") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val versions = house(scene, wall("near", red, side = 4), wall("far", green, side = 6), wall("too many", blue, side = 6))
      scene.lod(versions, NodeLod(band = 0, distances = ArraySeq(100), childrenAreVersions = true))
      val (near, far) = (versions.children(0), versions.children(1))
      scene.lod(near, NodeLod(end = 30))
      scene.lod(far, NodeLod(detail = 2, end = 500))
      def verdict(node: SceneNode, away: Double): ViewVerdict = {
        putAt(scene, versions, away)
        explained(scene, node).views(0).verdict
      }

      assert(verdict(near, 29).isDrawn && verdict(near, 31) == ViewVerdict.Ended(near, end = 30))
      assert(verdict(far, 31) == ViewVerdict.NotBegun(versions, begin = 100) && verdict(far, 101).isDrawn && verdict(far, 501) == ViewVerdict.Ended(far, end = 500))
      assert(!verdict(versions.children(2), 1000).isDrawn && explained(scene, versions.children(2)).toString.contains("`lod` of house has no distance for it"))
      scene.lod(near, NodeLod(begin = 200))
      assert(!verdict(near, 50).isDrawn && !verdict(near, 250).isDrawn)

      for (node <- ArraySeq(near, far)) {
        val refused = intercept[IllegalArgumentException](scene.lod(node, NodeLod(distances = ArraySeq(1), childrenAreVersions = true))).getMessage.nn
        assert(refused.contains("one distance chooses among them"))
      }
      val street = scene.add(Placement.id, name = "street")
      val inStreet = scene.add(Placement.id, name = "inner", under = street)
      scene.lod(inStreet, NodeLod(distances = ArraySeq(1), childrenAreVersions = true))
      assertThrows[IllegalArgumentException](scene.lod(street, NodeLod(distances = ArraySeq(1), childrenAreVersions = true)))
    }
  }
}
