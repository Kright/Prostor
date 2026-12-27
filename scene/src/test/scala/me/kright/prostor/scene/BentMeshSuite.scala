package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

class BentMeshSuite extends SceneSuite, ReadmeListings {
  private val zero = Pga3dPoint(0, 0, 0)
  private val steel = Material("steel", baseColor = LinearColor(0.5, 0.5, 0.55), metallic = 0.3)

  /** each vertex on one to four of the bones */
  private def onRandomBones(random: Random, mesh: Mesh, boneCount: Int, hasTangents: Boolean = false)(using Arena): Mesh = {
    val bones = BoneStream.allocate(mesh.positions.size)
    def share(): Double = if (random.nextInt(3) == 0) 0 else random.nextDouble()
    for (i <- 0 until bones.size) {
      bones.set(i, random.nextInt(boneCount), 0.1 + share(), random.nextInt(boneCount), share(), random.nextInt(boneCount), share(), random.nextInt(boneCount), share())
    }
    new Mesh(mesh.name, mesh.positions, mesh.surface, hasTangents, mesh.colors, mesh.indices, mesh.lods, bones = bones)
  }

  private def pose(random: Random, boneCount: Int): FlatArray[Placement] = FlatArray.from(ArraySeq.fill(boneCount) {
    Placement(Pga3dTranslator.addVector(TestCameras.vector(random, 2)).geometric(TestCameras.rotor(random)), scale = random.between(0.5, 2.0))
  })

  private def rest(boneCount: Int): FlatArray[Placement] = FlatArray.from(ArraySeq.fill(boneCount)(Placement.id))

  /** the vertices that are drawn now, with the indices and colours of the mesh */
  private def shown(scene: Scene, model: SceneModel, mesh: Mesh)(using VulkanDevice): Mesh = {
    val first = model.pooled(mesh).firstVertex
    val geometry = scene.tables.geometry
    val positions = bytesOf(geometry.positions.complete(_).slice(first, mesh.positions.size))
    val surfaces = bytesOf(geometry.surfaces.complete(_).slice(first, mesh.positions.size))
    val copies = Arena.ofAuto().nn
    new Mesh(mesh.name, new PositionStream(StreamMemory.copy(positions)(using copies)), new SurfaceStream(StreamMemory.copy(surfaces)(using copies)), mesh.hasTangents, mesh.colors, mesh.indices, mesh.lods)
  }

  /** @return the rows of all brackets of a list that updates the scene */
  private def brackets(scene: Scene)(using VulkanDevice): ArraySeq[String] = {
    val list = device.queue.record("test/update")(scene.tables.update(_))
    val rows = (0 until list.record.rowCount).map(list.record.labelOf).to(ArraySeq)
    device.queue.submit(list).await()
    rows
  }

  deviceTest("vertices, normals and tangents are those that the bones give in doubles, uv and colours stay, and the sphere has them all") {
    val random = new Random(1)
    withScene(dark, new OneVersion(0)) { scene =>
      for ((vertices, isColored, hasTangents) <- Seq((1, false, false), (50, true, true), (64, false, true), (70_000, true, false))) {
        val mesh = onRandomBones(random, TestParts.mesh(random, "mesh", vertices, isColored = isColored), boneCount = 200, hasTangents)
        val model = scene.load(Model(mesh, steel))
        val node = scene.add(model, at(3, 0, 0, scale = 2))
        for (_ <- 0 until 3) {
          val bones = pose(random, 200)
          scene.bend(model, bones)
          assert(brackets(scene).contains("bones"))
          val found = shown(scene, model, mesh)
          val expected = new BoneBlend(mesh, bones)
          val sphere = model.pooled(mesh).sphere
          for (i <- 0 until vertices) {
            assert((found.positions(i) - expected.position(i)).norm < 5e-6)
            requireDirection(found.surface.normal(i), expected.normal(i))
            if (hasTangents) {
              requireDirection(found.surface.tangent(i), expected.tangent(i))
              assert(found.surface.bitangentSign(i) == mesh.surface.bitangentSign(i))
            }
            assert(found.surface.u(i).equals(mesh.surface.u(i)) && found.surface.v(i).equals(mesh.surface.v(i)))
            assert((found.positions(i) - sphere.center).norm <= sphere.r + 5e-6)
          }
          val ofObject = scene.tables.objects.sphere(node.parts(0).firstSlot)
          assert((ofObject.center - at(3, 0, 0, scale = 2)(sphere.center)).norm < 1e-9 && Math.abs(ofObject.r - 2 * sphere.r) < 1e-9)
        }
      }
    }
  }

  /** where the blend has not made nothing of it */
  private def requireDirection(found: Pga3dVector, expected: Pga3dVector): Unit = {
    if (expected.norm > 0.05) assert((found - expected.normalizedByNorm).norm < 2e-4)
  }

  for (samples <- ArraySeq(1, 4)) deviceTest(s"it is drawn as an ordinary mesh of those vertices, and before the first pose as the one without bones, $samples samples a pixel") {
    withScene(daylight, new OneVersion(0)) { scene =>
      withDraws(daylight) { draws =>
        val straight = SolidMesh.sphere("ball", radius = 1, rings = 24)
        val ball = straight.onBones(0, 1)(point => 0.5 + point.x)
        val viewpoint = looking(zero, 320, 200)
        val model = scene.load(Model(ball, steel))
        val place = at(0.2, 0, 5)
        scene.add(model, place)

        def ordinary(mesh: Mesh): HdrTestPixels = withPicture(viewpoint, samples) { picture =>
          draws.prepare(picture.colorOverDepth.targets)
          device.queue.run("test/ordinary")(draws.draw(_, viewpoint, picture, ArraySeq(draws.thing(mesh, steel, place))))
          HdrTestPixels.of(picture)
        }

        var before = drawn(scene, viewpoint, samples)
        requireEqual(before, ordinary(straight), "at rest")
        for (i <- 1 to 3) {
          scene.bend(model, FlatArray.from(ArraySeq(Placement.id, Placement.at(0.3 * i, 0.2 * i, 0, pitch = 0.4 * i))))
          val seen = drawn(scene, viewpoint, samples)
          requireEqual(seen, ordinary(shown(scene, model, ball)), s"pose $i")
          assert(differing(seen, before).size > 1000)
          before = seen
        }
      }
    }
  }

  test("the example of a spring is that of the README") {
    requireListed("scene.bend(loaded, bones)")
  }

  deviceTest("a spring between two seats") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val place = Placement.at(0, 0, 5)
      val steel = Material("steel", baseColor = LinearColor(0.5, 0.5, 0.55))

      val spring = SolidMesh.cylinder("spring", radius = 0.05, length = 1).onBones(0, 1)(point => point.x + 0.5)
      val loaded = scene.load(Model(spring, steel))
      val node = scene.add(loaded, place)

      val short = drawn(scene, looking(zero, 128, 40))
      val bones = FlatArray.from(ArraySeq(Placement.id, Placement.id))
      bones(1) = Placement.at(0.2, 0, 0)
      scene.bend(loaded, bones)
      val long = drawn(scene, looking(zero, 128, 40))

      assert(node.isSeen && differing(short, long).nonEmpty)
      val sphere = scene.tables.objects.sphere(node.parts(0).firstSlot)
      assert((sphere.center - Pga3dPoint(0.1, 0, 5)).norm < 1e-6 && Math.abs(sphere.r - Math.hypot(0.6, Math.hypot(0.05, 0.05))) < 1e-6)
    }
  }

  deviceTest("it is bent once for a pose, not for an equal one, nor while no view may see it; a list that is given up leaves the pose to the next") {
    withScene(dark, new OneVersion(0)) { scene =>
      val mesh = TestShapes.wall(1).onBone(0)
      val model = scene.load(Model(mesh, steel))
      val bones = rest(1)

      def isBent: Boolean = brackets(scene).contains("bones")

      def move(x: Double): Unit = {
        bones(0) = Placement.at(x, 0, 0)
        scene.bend(model, bones)
      }

      def x: Double = shown(scene, model, mesh).positions.x(0) - mesh.positions.x(0)

      move(1)
      assert(!isBent, "stands nowhere")
      val nodes = ArraySeq.fill(2)(scene.add(model, at(0, 0, 5)))
      assert(isBent && x == 1 && !isBent)
      scene.bend(model, bones)
      assert(!isBent, "an equal pose")
      scene.bend(model, rest(1))
      move(1)
      assert(isBent, "there and back is another pose, for nobody compares with what was sent")

      scene.show(nodes(0), isShown = false)
      move(2)
      assert(isBent && x == 2, "one of two is hidden")
      scene.seenIn(nodes(1))
      move(3)
      assert(!isBent && x == 2, "nothing sees them")
      scene.show(nodes(0))
      assert(isBent && x == 3)

      move(4)
      device.queue.record("test/unwanted")(scene.tables.update(_)).close()
      assert(isBent && x == 4 && !isBent)
      nodes.foreach(scene.remove)
      move(5)
      assert(!isBent && scene.tables.objects.bent.isEmpty)
      scene.add(model, at(0, 0, 5))
      assert(isBent && x == 5)
    }
  }

  deviceTest("frames in flight keep the pose of their select while loaders make the buffers longer") {
    withScene(dark, new OneVersion(0)) { scene =>
      withScope { scope =>
        val viewpoint = looking(zero, 256, 64)
        val model = scene.load(Model(TestShapes.wall(1).onBone(0), glowing("lamp")))
        scene.add(model, at(0, 0, 10))
        val pictures = ArraySeq.fill(5)(scope(new HdrPicture("test", 256, 64)))

        def lit(picture: HdrPicture): ArraySeq[Double] = {
          val seen = HdrTestPixels.of(picture)
          ArraySeq(-3.0, -1.5, 0.0, 1.5, 3.0).filter { x =>
            val pixel = TestCameras.pictured(viewpoint.groups(0).cameras(0), Pga3dPoint(x, 0, 10))
            seen.nits((pixel.x * 256).toInt, 32).r > 0.9 * glow
          }
        }

        device.queue.flush().await()
        scope(new VulkanTestGate).holding {
          for (i <- 0 until 5) {
            scene.bend(model, FlatArray.from(ArraySeq(Placement.at(1.5 * i - 3, 0, 0))))
            scene.load(Model(TestShapes.sphere(rings = 4 << i), glowing(s"more $i")))
            if (i == 3) device.queue.record("test/unwanted")(draw(_, scene, viewpoint, pictures(i))).close()
            device.queue.run(s"test/frame $i")(draw(_, scene, viewpoint, pictures(i)))
          }
        }
        assert(pictures.map(lit) == ArraySeq(ArraySeq(-3.0), ArraySeq(-1.5), ArraySeq(0.0), ArraySeq(1.5), ArraySeq(3.0)))
      }
    }
  }

  deviceTest("two loads of one model have a pose each, all meshes of a model one together, and all that was taken comes back") {
    withScene(dark, new OneVersion(0)) { scene =>
      val geometry = scene.tables.geometry
      val taken = () => (geometry.taken, scene.tables.materials.numbers.taken)
      val before = taken()
      val meshes = ArraySeq(TestShapes.wall(1).onBone(0), TestShapes.wall(1).onBone(2), TestShapes.wall(2))
      val parts = meshes.map(MeshPart(_, steel))
      val whole = Model(Node("whole", parts = parts.take(1), children = ArraySeq(Node("below", parts = parts.drop(1)))))
      val models = ArraySeq.fill(2)(scene.load(whole))
      assert(models.forall(_.boneCount == 3))
      for ((model, i) <- models.zipWithIndex) {
        scene.add(model, at(0, 0, 5))
        scene.bend(model, FlatArray.from(ArraySeq.tabulate(3)(bone => Placement.at(10 * i + bone + 1, 0, 0))))
      }
      assert(brackets(scene).count(_ == "bones") == 1)
      for ((model, i) <- models.zipWithIndex; (mesh, bone) <- meshes.take(2).zip(Seq(0, 2))) {
        assert(shown(scene, model, mesh).positions.x(0) - mesh.positions.x(0) == 10 * i + bone + 1)
      }
      assert(models(0).pooled(meshes(2)) eq models(1).pooled(meshes(2)))
      val changes = () => meshes.take(2).map(models(0).pooled(_).vertexChanges)
      val were = changes()
      // the bone 1 moves nothing
      scene.bend(models(0), FlatArray.from(ArraySeq(Placement.at(1, 0, 0), Placement.id, Placement.at(8, 0, 0))))
      assert(brackets(scene).contains("bones") && changes() == ArraySeq(were(0), were(1) + 1), "a mesh whose own bones stand")
      assert(shown(scene, models(0), meshes(1)).positions.x(0) - meshes(1).positions.x(0) == 8)
      models.foreach(_.close())
      assert(scene.tables.objects.bent.isEmpty)
      for (_ <- 0 until 2) device.queue.run("test/empty")(_ => ()).await()
      assert(taken() == before)
    }
  }

  deviceTest("the errors of its versions stay metres when it is stretched, and a small change writes nothing") {
    withScene(dark, new OneVersion(0)) { scene =>
      val mesh = TestParts.mesh(new Random(1), "mesh").onBone(0)
      val model = scene.load(Model(mesh, steel))
      scene.add(model, at(0, 0, 5))
      val pooled = model.pooled(mesh)

      def errors: ArraySeq[Double] = records(scene.tables.geometry.versions, pooled.firstVersion, 3).map(_.error * pooled.sphere.r)

      for (scale <- Seq(1.0, 3.0, 0.5, 0.52)) {
        val expected = mesh.lods.map(_.error * (if (scale == 0.52) 0.52 / 0.5 else 1))
        scene.bend(model, FlatArray.from(ArraySeq(Placement(Placement.id.pose, scale))))
        update(scene.tables)
        for ((found, error) <- errors.zip(expected)) assert(Math.abs(found - error) < 1e-5, s"scale $scale")
      }
      model.close()
      val other = scene.load(Model(TestParts.mesh(new Random(2), "other"), steel))
      update(scene.tables)
      val ofOther = other.pooled(other.model.root.parts(0).mesh)
      assert(records(scene.tables.geometry.versions, ofOther.firstVersion, 3).map(_.error * ofOther.sphere.r).zip(Seq(0, 0.25, 0.5)).forall((a, b) => Math.abs(a - b) < 1e-6))
    }
  }

  deviceTest("what is no pose of the model is refused, and it stays as it was") {
    withScene(dark, new OneVersion(0)) { scene =>
      def refusal(body: => Unit): String = intercept[RuntimeException](body).getMessage.nn

      val mesh = Mesh.joined("pair", TestShapes.wall(1).onBone(0), TestShapes.wall(1).onBone(1))
      val model = scene.load(Model(mesh, steel))
      scene.add(model, at(0, 0, 5))
      assert(refusal(scene.bend(model, rest(1))).endsWith("has 2 bones and is given places of 1"))
      val bones = FlatArray.from(ArraySeq(Placement.at(1, 0, 0), Placement.at(Double.NaN, 0, 0)))
      assert(refusal(scene.bend(model, bones)).contains("the bone 1 is to stand at"))
      assert(!brackets(scene).contains("bones"))
      scene.bend(model, rest(5))
      val plain = scene.load(Model(TestShapes.wall(1), steel))
      assert(plain.boneCount == 0 && refusal(scene.bend(plain, rest(1))).contains("no mesh of the model"))
      assert(refusal(scene.live(mesh, steel, at(0, 0, 0))).contains("has bones"))
      withScene(dark, new OneVersion(0))(other => assert(refusal(other.bend(model, rest(2))).contains("loaded by another scene")))
      model.close()
      assert(refusal(scene.bend(model, rest(2))).contains("is closed"))
    }
  }
}
