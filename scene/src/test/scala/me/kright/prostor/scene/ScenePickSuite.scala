package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.VulkanDevice

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** What stands under a pixel, where that is known. */
class ScenePickSuite extends SceneSuite {
  private val zero = Pga3dPoint(0, 0, 0)
  private val view = looking(zero, 200, 160)
  private val paint = Material("paint")

  private def picked(scene: Scene, x: Int, y: Int, viewpoint: Viewpoint = view, without: ArraySeq[SceneNode] = ArraySeq.empty)(using VulkanDevice): ArraySeq[SceneHit] =
    Using.resource(scene.pick(viewpoint, x, y, without))(_.await())

  private def pickedAt(scene: Scene, point: Pga3dPoint, viewpoint: Viewpoint = view, without: ArraySeq[SceneNode] = ArraySeq.empty)(using VulkanDevice): ArraySeq[SceneHit] = {
    val (x, y) = pixelOf(viewpoint, point)
    picked(scene, x, y, viewpoint, without)
  }

  private def pixelOf(viewpoint: Viewpoint, point: Pga3dPoint): (Int, Int) = {
    val at = viewpoint.onDisplay(point).nn
    val group = viewpoint.groups(at.display)
    ((group.x + at.x * group.width).toInt, (group.y + at.y * group.height).toInt)
  }

  private def namesOf(hits: ArraySeq[SceneHit]): ArraySeq[String] = hits.filter(_.pixels == 0).map(_.node.root.name)

  private def named(scene: Scene, name: String, mesh: Mesh, material: Material, places: Placement*): SceneNode =
    scene.add(scene.load(new Model(Node(name, Placement.id, ArraySeq(MeshPart(mesh, material)), ArraySeq.empty), ArraySeq.empty)), FlatArray.from(places.to(ArraySeq)))

  /** 4 texels wide and high, those in the middle clear */
  private def frameMap(using Arena): Texture = {
    val texels = Array.tabulate(16)(i => (i % 4, i / 4)).flatMap((x, y) => Array(-1, -1, -1, if (x % 3 != 0 && y % 3 != 0) 0 else -1).map(_.toByte))
    TestParts.texture(new TexelImage("frame", 4, 4, TexelFormat.Rgba8, true, ArraySeq(StreamMemory.allocate(1, 64).copyFrom(MemorySegment.ofArray(texels)))))
  }

  private def pixelsTo(viewpoint: Viewpoint, x: Int, y: Int, place: Pga3dPoint): Double = {
    val at = viewpoint.onDisplay(place).nn
    val group = viewpoint.groups(at.display)
    Math.hypot(group.x + at.x * group.width - x - 0.5, group.y + at.y * group.height - y - 0.5)
  }

  deviceTest("a leaf is hit where it is and not in its hole, and what is behind follows; of glass the same") {
    withScene(daylight, new OneVersion(0)) { scene =>
      for (state <- ArraySeq(MaterialState.CutOut(0.5), MaterialState.Blended)) {
        val leaf = named(scene, "leaf", TestShapes.wall(2), Material("leaf", state, baseColorMap = frameMap), ahead(5))
        val ball = named(scene, "ball", TestShapes.sphere(rings = 32), paint, ahead(10))
        assert(namesOf(pickedAt(scene, Pga3dPoint(0, 0, 5))) == ArraySeq("ball"), state)
        assert(namesOf(pickedAt(scene, Pga3dPoint(0.9, 0, 5))) == ArraySeq("leaf"), state)
        val beside = named(scene, "beside", TestShapes.wall(8), paint, ahead(12))
        val hits = pickedAt(scene, Pga3dPoint(0.9, 0.9, 5))
        assert(namesOf(hits) == ArraySeq("leaf", "beside"), state)
        assert((hits(0).place - Pga3dPoint(0.9, 0.9, 5)).norm < 0.02 && Math.abs(hits(1).place.z - 12) < 1e-5, hits)
        ArraySeq(leaf, ball, beside).foreach(scene.remove)
      }
    }
  }

  deviceTest("a pane that is almost clear and one that lets light through are hit, and what is behind them") {
    withScene(daylight, new OneVersion(0)) { scene =>
      named(scene, "clear", TestShapes.wall(2), Material("clear", MaterialState.Blended, opacity = 0.1), ahead(4))
      named(scene, "pane", TestShapes.wall(2), Material("pane", transmission = 1), ahead(5))
      named(scene, "nothing", TestShapes.wall(2), Material("nothing", MaterialState.Blended, opacity = 0.01), ahead(6))
      named(scene, "marking", TestShapes.wall(2), Material("marking", MaterialState.Marking()), ahead(10))
      named(scene, "wall", TestShapes.wall(6), paint, ahead(10))
      assert(namesOf(picked(scene, 100, 80)) == ArraySeq("clear", "pane", "marking", "wall"))
    }
  }

  deviceTest("a marking a little under its road comes before it, as the frame shows them") {
    def ground(name: String, y: Double)(using Arena): Mesh =
      SolidMesh.pane(name, Pga3dPoint(-9, y, 2), Pga3dPoint(9, y, 2), Pga3dPoint(9, y, 40), Pga3dPoint(-9, y, 40))

    withScene(daylight, new OneVersion(0)) { scene =>
      named(scene, "road", ground("road", -2), paint.copy(doubleSided = true), Placement.id)
      named(scene, "marking", ground("marking", -2.05), Material("marking", MaterialState.Marking(), doubleSided = true), Placement.id)
      named(scene, "pipe", ground("pipe", -3), paint.copy(doubleSided = true), Placement.id)
      assert(namesOf(pickedAt(scene, Pga3dPoint(0, -2, 15))) == ArraySeq("marking", "road", "pipe"))
    }
  }

  deviceTest("a mesh is hit where its bones have bent it, and a material where its GLSL has moved it") {
    withScene(daylight, new OneVersion(0), TestTypes.waving) { scene =>
      val arm = new TestArm(length = 2, bones = 8)
      val model = scene.load(Model(arm.tube("arm", radius = 0.1), paint))
      scene.add(model, ahead(8))
      val pose = arm.rest
      assert(pickedAt(scene, Pga3dPoint(1.9, 0, 8)).nonEmpty)
      arm.bend(pose, Math.PI)
      scene.bend(model, pose)
      assert(pickedAt(scene, Pga3dPoint(1.9, 0, 8)).isEmpty)
      val end = pickedAt(scene, Pga3dPoint(0.05, 4 / Math.PI, 8))
      assert(end(0).pixels == 0 && Math.abs(end(0).place.z - 7.9) < 0.02, end)

      val wave = named(scene, "wave", TestShapes.wall(4, cells = 64), Material("wave", slot = MaterialSlot("waving", Map("metres" -> 0.3), Map.empty)), ahead(5))
      val hits = pickedAt(scene, Pga3dPoint(-Math.PI / 14, 0, 5)).filter(_.node.root eq wave)
      assert(Math.abs(hits(0).place.z - 4.7) < 0.02, hits)
    }
  }

  deviceTest("a post thinner than a pixel is hit in its pixel, and from the pixels beside it after what is there") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val metresOfPixel = 1 / pixelsOfMetre(160, 20, fovY = 0.8)
      named(scene, "post", TestShapes.wall(0.3 * metresOfPixel), paint, ArraySeq.tabulate(400)(i => ahead(20, y = (i - 200) * 0.3 * metresOfPixel))*)
      val (x, y) = pixelOf(view, Pga3dPoint(0, 0, 20))
      val columns = (-6 to 6).map(aside => picked(scene, x + aside, y).map(_.pixels).headOption)
      assert(columns.count(_.contains(0.0)) == 1 || columns.count(_.contains(0.0)) == 2, columns)
      assert(columns.head.isEmpty && columns.last.isEmpty && columns(4).exists(pixels => pixels > 0.8 && pixels < 2), columns)

      named(scene, "wall", TestShapes.wall(40), paint, ahead(30))
      val hits = picked(scene, x + 3, y)
      assert(hits(0).node.name == "wall" && hits(0).pixels == 0 && hits(1).node.name == "post" && hits(1).pixels > 1, hits)
    }
  }

  deviceTest("four things from front to back, of whichever stand; what is left out is looked through, all that is below it too") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val row = named(scene, "row", TestShapes.wall(2), paint, ArraySeq.tabulate(6)(i => ahead(20 - 2 * i))*)
      val yard = scene.add(ahead(2), "yard")
      val near = scene.add(scene.load(Model(TestShapes.wall(1), paint)), Placement.id, under = yard)
      val hits = picked(scene, 100, 80)
      assert(hits.map(hit => (hit.node.root, hit.stand)) == ArraySeq((yard, 0), (row, 5), (row, 4), (row, 3)) && (hits(0).node eq near))
      assert(hits.map(hit => Math.round(hit.place.z)) == ArraySeq(2L, 10L, 12L, 14L))
      assert(picked(scene, 100, 80, without = ArraySeq(yard)).map(_.stand) == ArraySeq(5, 4, 3, 2))
      assert(picked(scene, 100, 80, without = ArraySeq(row)).map(_.node) == ArraySeq(near))
      assert(picked(scene, 100, 80, without = ArraySeq(row, near)).isEmpty)
      scene.show(yard, isShown = false)
      assert(picked(scene, 100, 80).map(_.stand) == ArraySeq(5, 4, 3, 2))
      scene.remove(yard)
      assert(intercept[IllegalStateException](picked(scene, 100, 80, without = ArraySeq(near))).getMessage.nn.contains("not in the scene"))
    }
  }

  deviceTest("copies of a part belong to their stand") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val copies = FlatArray.from(ArraySeq(Placement.at(-1, 0, 0), Placement.at(1, 0, 0), Placement.at(0, 1, 0)))
      val fence = new Node("fence", Placement.id, ArraySeq(MeshPart(TestShapes.wall(0.5), paint)), ArraySeq.empty, copies)
      scene.add(scene.load(new Model(fence, ArraySeq.empty)), FlatArray.from(ArraySeq(ahead(20), ahead(10))))
      assert(pickedAt(scene, Pga3dPoint(1, 0, 10)).map(_.stand) == ArraySeq(1))
      assert(pickedAt(scene, Pga3dPoint(0, 1, 20)).map(_.stand) == ArraySeq(0))
    }
  }

  deviceTest("what has ended by its distance is not hit, what is past its end in the frame alone") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val leaf = named(scene, "leaf", TestShapes.wall(2), paint, ahead(10))
      named(scene, "wall", TestShapes.wall(9), paint, ahead(20))
      scene.lod(leaf, NodeLod(end = 30, band = 0))
      assert(namesOf(picked(scene, 100, 80)) == ArraySeq("leaf", "wall"))
      scene.lod(leaf, NodeLod(end = 5, band = 0))
      assert(namesOf(picked(scene, 100, 80)) == ArraySeq("wall"))
    }
  }

  displaysTest("on three displays each answers by its own camera, at a seam for what is over it too, and between them there is nothing") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val monitors = TestMirrors.monitors(width = 120, height = 68)
      val spaced = monitors.copy(groups = monitors.groups.zipWithIndex.map((group, i) => group.copy(x = i * 130)))
      for (i <- spaced.groups.indices; share <- ArraySeq(0.0, 0.5, 0.999)) {
        val group = spaced.groups(i)
        val way = group.cameras(0).towards(share, 0.5).normalizedByNorm
        val ball = named(scene, s"ball $i $share", TestShapes.sphere(rings = 16), paint, TestScenes.at(way.x * 40, way.y * 40, way.z * 40, scale = 0.3))
        val hits = picked(scene, group.x + (share * group.width).toInt, group.y + 34, spaced)
        assert(namesOf(hits) == ArraySeq(ball.name), s"$i $share")
        scene.remove(ball)
      }
      val middle = spaced.groups(1)
      val over = middle.cameras(0).towards(1 + 2.0 / middle.width, 0.5).normalizedByNorm * 30
      val post = named(scene, "post", TestShapes.wall(0.3), paint, TestScenes.at(over.x, over.y, over.z))
      val hits = picked(scene, middle.x + middle.width - 1, 34, spaced)
      assert(hits.map(_.node) == ArraySeq(post) && hits(0).pixels > 1 && hits(0).pixels < 3, hits)
      assert(picked(scene, middle.x + middle.width + 3, 34, spaced).isEmpty && picked(scene, -1, 34, spaced).isEmpty)
    }
  }

  deviceTest("a mirror is hit itself, not what it shows; the sky is nothing, an empty scene too") {
    withScene(daylight, new OneVersion(0)) { scene =>
      assert(picked(scene, 100, 80).isEmpty)
      named(scene, "mirror", TestShapes.wall(1), MirrorMaterial(Material("silver")), ahead(5))
      named(scene, "behind the viewer", TestShapes.sphere(rings = 16), paint, ahead(-5))
      val hits = picked(scene, 100, 80)
      assert(namesOf(hits) == ArraySeq("mirror") && hits.size == 1 && Math.abs(hits(0).place.z - 5) < 1e-5)
      assert(picked(scene, 5, 5).isEmpty)
    }
  }

  deviceTest("the first of the hits is what the picture shows there, at the place the picture has") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      val random = new Random(7)
      val rock = scene.load(SwitchShapes.rock())
      for (eye <- ArraySeq(zero, Pga3dPoint(100_000, 0, -70_000))) {
        val rocks = scene.add(rock, FlatArray.from(ArraySeq.fill(300) {
          TestScenes.at(eye.x + random.between(-9.0, 9.0), random.between(-7.0, 7.0), eye.z + random.between(8.0, 40.0), random.between(0.3, 1.5))
        }))
        val viewpoint = looking(eye, 200, 160)
        withPicture(viewpoint, samples = 1) { picture =>
          scene.prepare(picture.colorOverDepth.targets)
          device.queue.run("test/scene")(draw(_, scene, viewpoint, picture))
          var things = 0
          for (_ <- 0 until 150) {
            val (x, y) = (random.nextInt(200), random.nextInt(160))
            var pixel: HdrPixel | Null = null
            device.queue.run("test/pixel")(list => pixel = picture.pixel(list, viewpoint, x, y))
            val place = Using.resource(pixel.nn)(_.await()).place
            val hits = picked(scene, x, y, viewpoint)
            if (place != null) {
              things += 1
              assert(hits.exists(hit => hit.pixels == 0 && (hit.place - place).norm < 0.002), s"$x, $y: $place, $hits")
            }
            hits.foreach(hit => assert(pixelsTo(viewpoint, x, y, hit.place) <= hit.pixels + 0.8, hit))
          }
          assert(things > 50)
        }
        scene.remove(rocks)
      }
    }
  }

  deviceTest("the frame after a question is what it would have been, bit for bit, though the question was the first to see a change") {
    def frames(isAsked: Boolean): ArraySeq[HdrTestPixels] = withScene(daylight, new LodByError(pixels = 1, band = 0.5)) { scene =>
      scene.skipsCovered = true
      val arm = new TestArm(length = 2, bones = 8)
      val bent = scene.load(Model(arm.tube("arm", radius = 0.1), paint))
      val pose = arm.rest
      scene.add(bent, ahead(6, y = -1))
      val trees = scene.add(scene.load(SwitchShapes.tree()), FlatArray.from(ArraySeq.tabulate(12)(i => ahead(8 + 6 * i, x = i % 5 - 2))))
      named(scene, "pane", TestShapes.wall(1), Material("pane", MaterialState.Blended, opacity = 0.3), ahead(5))
      withPicture(view) { picture =>
        scene.prepare(picture.colorOverDepth.targets)
        ArraySeq.tabulate(4) { i =>
          scene.move(trees, 0, ahead(8 + i))
          arm.bend(pose, 0.3 * i)
          scene.bend(bent, pose)
          if (isAsked) assert(picked(scene, 100, 80, without = if (i == 2) ArraySeq(trees) else ArraySeq.empty).nonEmpty)
          device.queue.run("test/scene")(draw(_, scene, view, picture))
          HdrTestPixels.of(picture)
        }
      }
    }

    for (((asked, plain), i) <- frames(isAsked = true).zip(frames(isAsked = false)).zipWithIndex) requireEqual(asked, plain, s"the frame $i")
  }

  deviceTest("several questions stand side by side, an answer is of the scene as it was asked about, and a closed one gives none") {
    withScene(daylight, new OneVersion(0)) { scene =>
      scene.preparePicks()
      val wall = named(scene, "wall", TestShapes.wall(2), paint, ahead(10))
      val before = scene.pick(view, 100, 80)
      scene.remove(wall)
      named(scene, "other", TestShapes.wall(2), paint, ahead(10))
      val after = scene.pick(view, 100, 80)
      assert(after.await().map(_.node.name) == ArraySeq("other") && before.ready.nn.map(_.node) == ArraySeq(wall))
      before.close()
      after.close()
      assert(before.ready.nn.map(_.node) == ArraySeq(wall))

      val closed = scene.pick(view, 100, 80)
      closed.close()
      assert(closed.ready == null)
      intercept[IllegalStateException](closed.await())
      assert(namesOf(picked(scene, 100, 80)) == ArraySeq("other"))
    }
  }
}
