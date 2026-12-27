package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What a scene draws, against the draws of things one by one. */
class SceneDrawSuite extends SceneSuite {
  private val types = ArraySeq(TestTypes.tinted, TestTypes.swinging)

  private def spot(random: Random, around: Pga3dPoint, near: Double, far: Double): Placement = {
    val towards = TestCameras.vector(random, 1).normalizedByNorm
    val at = around + towards * random.between(near, far)
    Placement(Pga3dTranslator.addVector(at.toVectorUnsafe).geometric(TestCameras.rotor(random)), scale = random.between(0.4, 1.6))
  }

  /** shapes in all buckets of three types, one of them with indices of 32 bits, with versions; as trees and as forests */
  private def fill(scene: Scene, random: Random, around: Pga3dPoint): ArraySeq[SceneNode] = {
    val terrain = MeshShapes.terrain(cells = 260, minX = -1, minZ = -1, side = 2, (x, z) => 0.3 * MeshShapes.noisy(3 * x, 3 * z))
    val sphere = TestShapes.sphere(rings = 24)
    val coarse = MeshShapes.withLods(sphere, MeshLod(0, sphere.indices.size, 0), MeshLod(0, sphere.indices.size / 6 * 3, 0.5))
    val meshes = ArraySeq(coarse, TestShapes.sphere(color = LinearColor(0.9, 0.5, 0.2), rings = 7), terrain)
    val hole = TestShapes.plain("hole", 255, 255, 255, 160)
    val slots = ArraySeq(null, TestTypes.tintedSlot(0.2, 0.9, 0.4, TestShapes.plain("tint", 255, 255, 255)), TestTypes.swingingSlot(0.3))
    val materials = for (slot <- slots; state <- ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5), MaterialState.Blended); doubleSided <- ArraySeq(false, true)) yield {
      Material(s"$slot $state $doubleSided", state, doubleSided, baseColor = LinearColor(0.7, 0.6, 0.4), roughness = 0.4, slot = slot, opacity = 0.7,
        baseColorMap = if (state == MaterialState.Opaque) null else hole)
    }

    def part(): MeshPart = MeshPart(meshes(random.nextInt(meshes.size)), materials(random.nextInt(materials.size)))

    val placed = for (i <- ArraySeq.range(0, 24)) yield {
      val below = Node("below", spot(random, Pga3dPoint(0, 0, 0), 0.5, 2), ArraySeq(part()), ArraySeq.empty)
      val model = scene.load(new Model(Node(s"model $i", Placement.id, ArraySeq(part()), ArraySeq(below)), ArraySeq.empty))
      if (i % 2 == 0) scene.add(model, spot(random, around, 4, 25))
      else scene.add(model, FlatArray.from(ArraySeq.fill(12)(spot(random, around, 5, 40))))
    }
    assert(placed.flatMap(TestParts.withDescendants).flatMap(_.parts).map(_.bucket).distinct.size > 12)
    placed
  }

  for (samples <- ArraySeq(1, 4); eye <- ArraySeq(Pga3dPoint(0.3, 1.7, 0.9), Pga3dPoint(1e6 + 0.123, 3.7, -7e5))) {
    displaysTest(s"trees and forests of all buckets are, bit for bit, what draws of their own make of them, on three displays, $samples samples a pixel, at $eye") {
      withScene(daylight, new OneVersion(0), types*) { scene =>
        withDraws(daylight, types*) { draws =>
          val random = new Random(3)
          val nodes = fill(scene, random, around = eye)
          val viewpoint = TestCameras.cockpit(Pga3dTranslator.addVector(eye.toVectorUnsafe).geometric(TestCameras.rotor(random)), width = 320, height = 200)
          val first = drawn(scene, viewpoint, samples).save(s"scene-$samples")
          requireEqual(first, plain(draws, scene, viewpoint, samples), "added")

          scene.emit(nodes(0), 0.25)
          scene.move(nodes(0), spot(random, eye, 2, 5))
          scene.move(nodes(1), 3, spot(random, eye, 2, 5))
          scene.move(nodes(2).node("below"), spot(random, Pga3dPoint(0, 0, 0), 0.5, 2))
          scene.remove(nodes(3))
          val second = drawn(scene, viewpoint, samples)
          requireEqual(second, plain(draws, scene, viewpoint, samples), "moved")
          assert(differing(first, second).size > 1000)
        }
      }
    }
  }

  deviceTest("the box of a node is around the boxes of all meshes below it, at each stand and copy; null for one that draws nothing") {
    val brick = SolidMesh.box("brick", -0.2, 0, -0.5, 0.3, 1, 0.5)
    val random = new Random(5)
    withScene(daylight, new OneVersion(0), types*) { scene =>
      for (standCount <- Seq(1, 3)) {
        val tree = TestParts.tree(random, "n", depth = 3)(ArraySeq(MeshPart(brick, Material("brick"))))
        val root = scene.add(scene.load(new Model(tree, ArraySeq.empty)), TestParts.placements(random, standCount))
        assert(TestParts.withDescendants(root).size > 3)
        for (node <- TestParts.withDescendants(root); stand <- 0 until standCount) {
          val corners = for (below <- TestParts.withDescendants(node); _ <- below.parts; ofStand = below.objectCount / standCount; i <- 0 until ofStand; corner <- brick.box.vertices)
            yield TestParts.standing(below, stand * ofStand + i)(corner)
          val box = node.box(stand).nn
          val error = (corners.reduce(_ min _) - box.min).norm + (corners.reduce(_ max _) - box.max).norm
          assert(error < 1e-9 * (1 + corners.map(corner => (corner - Pga3dPoint(0, 0, 0)).norm).max), s"$node, stand $stand")
        }
      }
      assert(SceneNode.empty("nothing", Placement.id, null).box() == null)
    }
  }

  deviceTest("each version is drawn from its own triangles, chosen by the rule or fixed for a node, the last one for a mesh with fewer") {
    val rule = new OneVersion(0)
    withScene(daylight, rule, types*) { scene =>
      withDraws(daylight, types*) { draws =>
        val eye = Pga3dPoint(0, 0, 0)
        val nodes = fill(scene, new Random(4), eye)
        val viewpoint = looking(eye, 400, 300)
        val versions = ArraySeq.tabulate(2)(lod => plain(draws, scene, viewpoint, lod = lod))
        assert(differing(versions(0), versions(1)).size > 400)
        for (lod <- ArraySeq(0, 1)) {
          rule.wanted = lod
          requireEqual(drawn(scene, viewpoint), versions(lod), s"version $lod by the rule")
          rule.wanted = 1 - lod
          nodes.foreach(scene.fixVersion(_, lod))
          requireEqual(drawn(scene, viewpoint), versions(lod), s"version $lod fixed")
          nodes.foreach(scene.fixVersion(_, null))
          requireEqual(drawn(scene, viewpoint), versions(1 - lod), s"version ${1 - lod}, not fixed any more")
        }
      }
    }
  }

  deviceTest("an empty scene shows the environment, so does one where all is hidden, removed or behind; its lights may be none") {
    val environment = daylight
    withScene(environment, new OneVersion(0)) { scene =>
      val viewpoint = looking(Pga3dPoint(5, 6, 7), 64, 48)
      val camera = viewpoint.groups(0).cameras(0)

      def requireSky(what: String): Unit = {
        val seen = drawn(scene, viewpoint)
        for ((x, y) <- seen.all) {
          val height = 0.5 + 0.5 * camera.towards((x + 0.5) / 64, (y + 0.5) / 48).normalizedByNorm.y
          val expected = environment.ground.b + (environment.sky.b - environment.ground.b) * height
          assert(Math.abs(seen.nits(x, y).b / expected - 1) < 2e-3, s"$what, $x, $y")
        }
      }

      requireSky("empty")
      val wall = scene.load(Model(TestShapes.wall(100), Material("wall")))
      val before = scene.add(wall, ahead(20))
      assert(intercept[Exception](requireSky("a wall before the eyes")).getMessage.contains("a wall before the eyes"))
      scene.show(before, isShown = false)
      requireSky("hidden")
      scene.show(before)
      scene.remove(before)
      requireSky("removed")
      scene.add(wall, ahead(-20))
      requireSky("behind")
    }

    val moonless = new Moonless(Radiance(10, 20, 30))
    withScene(moonless, new OneVersion(0)) { scene =>
      scene.add(scene.load(Model(TestShapes.wall(100), Material("wall", baseColor = LinearColor(0.5, 0.5, 0.5)))), ahead(20))
      val seen = drawn(scene, looking(Pga3dPoint(0, 0, 0), 16, 16)).nits(8, 8)
      assert(seen.b > 10 && seen.b < 20)
    }
  }

  deviceTest("a car stands on its wheels: a wheel turned by its name turns, the others stay, the car takes all of them along") {
    withScene(dark, new OneVersion(0)) { scene =>
      val spoke = glowing("spoke", color = LinearColor(1, 0, 0))
      val wheel = MeshPart(TestShapes.wall(0.5), spoke)
      val names = ArraySeq("wheel_fl", "wheel_fr")
      val wheels = names.zipWithIndex.map((name, i) => Node(name, TestScenes.at(1 - 2 * i, 0, 0), ArraySeq(wheel), ArraySeq.empty))
      val car = scene.add(scene.load(new Model(Node("car", Placement.id, ArraySeq.empty, wheels), ArraySeq.empty)), ahead(10))
      val viewpoint = looking(Pga3dPoint(0, 0, 0), 400, 200)
      val camera = viewpoint.groups(0).cameras(0)

      def isRed(seen: HdrTestPixels, x: Double, y: Double): Boolean = {
        val at = TestCameras.pictured(camera, Pga3dPoint(x, y, 10))
        seen.nits((at.x * 400).toInt, (at.y * 200).toInt).r > glow / 2
      }

      val still = drawn(scene, viewpoint)
      assert(isRed(still, 1.2, 0.2) && !isRed(still, 1.3, 0) && isRed(still, -1.2, 0.2) && !isRed(still, -1.3, 0))

      val eighth = Pga3dRotor(s = Math.cos(Math.PI / 8), xy = Math.sin(Math.PI / 8), xz = 0, yz = 0)
      scene.move(car.node("wheel_fl"), Pga3dTranslator.addVector(Pga3dVector(1, 0, 0)).geometric(eighth))
      val turned = drawn(scene, viewpoint)
      assert(!isRed(turned, 1.2, 0.2) && isRed(turned, 1.3, 0) && isRed(turned, -1.2, 0.2) && !isRed(turned, -1.3, 0))

      scene.move(car, Pga3dTranslator.addVector(Pga3dVector(0.5, 0.6, 10)).toMotor)
      val driven = drawn(scene, viewpoint)
      assert(!isRed(driven, 1.7, 0.8) && isRed(driven, 1.8, 0.6) && isRed(driven, -0.7, 0.8))
      assert((car.node("wheel_fl").inWorld().pose.origin - Pga3dPoint(1.5, 0.6, 10)).norm < 1e-12)
    }
  }

  deviceTest("what emits is dimmed for a node and all below it, or for one material there, and not for others of the same model") {
    withScene(dark, new OneVersion(0)) { scene =>
      val brake = MeshPart(TestShapes.wall(0.5), glowing("brake", color = LinearColor(1, 0, 0)))
      val head = MeshPart(TestShapes.wall(0.5), glowing("head", color = LinearColor(0, 1, 0)))
      val lamps = Node("lamps", Placement.id, ArraySeq(brake), ArraySeq(Node("inner", TestScenes.at(1, 0, 0), ArraySeq(head), ArraySeq.empty)))
      val model = scene.load(new Model(lamps, ArraySeq.empty))
      val (upper, lower) = (scene.add(model, ahead(10, y = 1)), scene.add(model, ahead(10, y = -1)))
      val viewpoint = looking(Pga3dPoint(0, 0, 0), 256, 256)

      def glows(node: SceneNode): (Double, Double) = {
        val seen = drawn(scene, viewpoint)
        val ArraySeq(red, green) = ArraySeq(node, node.node("inner")).map { lamp =>
          val at = TestCameras.pictured(viewpoint.groups(0).cameras(0), lamp.inWorld().pose.origin)
          seen.nits((at.x * 256).toInt, (at.y * 256).toInt)
        }: @unchecked
        (Math.round(red.r / glow * 100) / 100.0, Math.round(green.g / glow * 100) / 100.0)
      }

      assert(glows(upper) == (1, 1) && glows(lower) == (1, 1))
      scene.emit(upper, 0.5)
      assert(glows(upper) == (0.5, 0.5) && glows(lower) == (1, 1))
      scene.emit(upper, 0, model.material("brake"))
      assert(glows(upper) == (0, 0.5) && glows(lower) == (1, 1))
      scene.emit(lower.node("inner"), 2)
      assert(glows(upper) == (0, 0.5) && glows(lower) == (1, 2))
    }
  }

  deviceTest("a hidden node hides what is below it; what is shown again above a hidden node stays hidden; views see the kinds that all above allow") {
    withScene(dark, new OneVersion(0)) { scene =>
      val part = MeshPart(TestShapes.wall(0.5), glowing("lamp"))
      val chain = Node("a", Placement.id, ArraySeq(part), ArraySeq(Node("b", TestScenes.at(1, 0, 0), ArraySeq(part),
        ArraySeq(Node("c", TestScenes.at(1, 0, 0), ArraySeq(part), ArraySeq.empty)))))
      val root = scene.add(scene.load(new Model(chain, ArraySeq.empty)), ahead(10, x = -1))
      val viewpoint = looking(Pga3dPoint(0, 0, 0), 256, 256)

      def shown: String = {
        val seen = drawn(scene, viewpoint)
        ArraySeq("a", "b", "c").filter { name =>
          val at = TestCameras.pictured(viewpoint.groups(0).cameras(0), root.node(name).inWorld().pose.origin)
          seen.nits((at.x * 256).toInt, (at.y * 256).toInt).r > glow / 2
        }.mkString
      }

      assert(shown == "abc")
      scene.show(root.node("b"), isShown = false)
      assert(shown == "a")
      scene.show(root, isShown = false)
      scene.show(root.node("b"))
      assert(shown == "")
      scene.show(root)
      assert(shown == "abc")
      scene.seenIn(root.node("b"), ViewKind.Shadow, ViewKind.Mirror)
      assert(shown == "a")
      scene.seenIn(root.node("c"), ViewKind.Display)
      assert(shown == "a")
      scene.seenIn(root.node("b"), ViewKind.values*)
      assert(shown == "abc")
    }
  }

  deviceTest("parameters of a type of one's own change what one material shows, in the frame that changes them") {
    withScene(dark, new OneVersion(0), types*) { scene =>
      val white = TestShapes.plain("white", 255, 255, 255)
      val screens = ArraySeq(-1.0, 1.0).map { x =>
        val model = scene.load(Model(TestShapes.wall(1), Material("screen", slot = TestTypes.tintedSlot(1, 0, 0, white))))
        scene.add(model, ahead(10, x))
        model
      }
      val viewpoint = looking(Pga3dPoint(0, 0, 0), 256, 256)

      def seen(x: Double): Radiance = {
        val at = TestCameras.pictured(viewpoint.groups(0).cameras(0), Pga3dPoint(x, 0, 10))
        drawn(scene, viewpoint).nits((at.x * 256).toInt, (at.y * 256).toInt)
      }

      assert(seen(-1).r > 0.99 * glow && seen(1).r > 0.99 * glow)
      val screen = screens(0).parameters("screen", TestTypes.tinted)
      scene.change(screen, screen.value.copy(red = 0, green = 0.5))
      assert(seen(-1).r == 0 && Math.abs(seen(-1).g / glow - 0.5) < 1e-3 && seen(1).r > 0.99 * glow)
    }
  }
}


class SceneWithoutCountSuite extends SceneDrawSuite, WithoutDrawCount
