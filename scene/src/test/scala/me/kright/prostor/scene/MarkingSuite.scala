package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What lies on a surface: `MaterialState.Marking`. */
class MarkingSuite extends SceneSuite {
  private val red = LinearColor(1, 0, 0)
  private val green = LinearColor(0, 1, 0)
  private val blue = LinearColor(0, 0, 1)
  private val eye = Pga3dPoint(0, 1.2, 0)

  private def paint(name: String, color: LinearColor = red, opacity: Double = 1, layer: Int = 0): Material =
    glowing(name, MaterialState.Marking(layer), color).copy(opacity = opacity)

  private def add(scene: Scene, mesh: Mesh, material: Material, at: Placement = Placement.id): SceneNode = scene.add(scene.load(Model(mesh, material)), at)

  private def level(cells: Int, minX: Double, minZ: Double, side: Double): Mesh = MeshShapes.terrain(cells, minX, minZ, side, (_, _) => 0.0)

  /** squares in the plane of the ground, 3 to 500 metres away, that share no vertex with it */
  private def patches(scene: Scene, material: Material): SceneNode = {
    val places = ArraySeq.tabulate(12)(i => 3 * Math.pow(1.6, i)).map(z => TestScenes.at(z / 3, 0, z, scale = z / 4))
    scene.add(scene.load(Model(level(cells = 3, minX = -0.5, minZ = 0, side = 1), material)), FlatArray.from(places))
  }

  private def asphalt(scene: Scene): SceneNode = add(scene, level(cells = 7, minX = -600, minZ = -1, side = 1200), glowing("asphalt", color = blue))

  private def cockpit: Viewpoint = TestCameras.cockpit(Pga3dTranslator.addVector(eye.toVectorUnsafe).toMotor, width = 640, height = 400)

  for (samples <- ArraySeq(1, 4)) displaysTest(s"a marking in the plane of the asphalt is whole on three displays from 3 to 500 metres, and as a blended thing it is torn, $samples samples") {
    withScene(dark, new OneVersion(0)) { scene =>
      val material = patches(scene, paint("paint")).parts(0).material
      val alone = drawn(scene, cockpit, samples)
      val covered = alone.all.filter(alone.nits(_, _).r > 0)
      assert(covered.size > 3000)

      asphalt(scene)
      val seen = drawn(scene, cockpit, samples).save(s"marking-$samples")
      assert(covered.forall((x, y) => seen.nits(x, y).r == alone.nits(x, y).r))

      scene.change(material, material.value.copy(state = MaterialState.Blended))
      val torn = drawn(scene, cockpit, samples)
      assert(covered.count((x, y) => torn.nits(x, y).r < alone.nits(x, y).r) > covered.size / 10)
    }
  }

  deviceTest("a marking is hidden by what stands before it, but for two pixels at its foot, and by the ground that lies over it") {
    withScene(dark, new OneVersion(0)) { scene =>
      val viewpoint = looking(eye, 400, 400)
      asphalt(scene)
      val post = add(scene, TestShapes.wall(1), glowing("post"), TestScenes.at(0, 0.5, 5))
      val before = drawn(scene, viewpoint)
      add(scene, level(cells = 1, minX = -2, minZ = 4, side = 4), paint("under", green), TestScenes.at(0, -0.1, 0))
      requireEqual(drawn(scene, viewpoint), before, "under the ground")

      add(scene, level(cells = 1, minX = -2, minZ = 4, side = 4), paint("paint"))
      val seen = drawn(scene, viewpoint)
      scene.show(post, isShown = false)
      val open = drawn(scene, viewpoint)
      val ofPost = before.all.filter(before.nits(_, _).g > 0.99 * glow)
      val foot = ofPost.map(_.y).max
      val through = ofPost.filter(open.nits(_, _).r > 0).filter(seen.nits(_, _).g < 0.99 * glow)
      assert(through.forall(_.y >= foot - 2), s"the foot is at $foot")
      assert(ofPost.count(open.nits(_, _).r > 0) > 1000)
    }
  }

  deviceTest("the larger layer is above, in whatever order they come, and a changed material goes to its new layer") {
    withScene(dark, new OneVersion(0)) { scene =>
      val wall = TestShapes.wall(4)
      add(scene, TestShapes.wall(100), glowing("house"), ahead(10))
      val above = add(scene, wall, paint("above", red, layer = 7), ahead(10)).parts(0).material
      add(scene, TestShapes.wall(4), paint("below", green, layer = -3), ahead(10))
      add(scene, TestShapes.wall(4, cells = 3), paint("half", blue, opacity = 0.5, layer = 2).copy(doubleSided = true), ahead(10))

      def requireMiddle(r: Double, g: Double, b: Double): Unit = {
        val nits = drawn(scene, looking(Pga3dPoint(0, 0, 0), 16, 16)).nits(8, 8)
        assert(ArraySeq(nits.r / glow - r, nits.g / glow - g, nits.b / glow - b).forall(Math.abs(_) < 2e-3), nits)
      }

      requireMiddle(1, 0, 0)
      scene.change(above, above.value.copy(state = MaterialState.Marking(layer = 1)))
      requireMiddle(0.5, 0, 0.5)
      scene.change(above, above.value.copy(state = MaterialState.Marking(layer = -4)))
      requireMiddle(0, 0.5, 0.5)
    }
  }

  deviceTest("a marking leaves the depth as it was, is under glass, and hides the sky where nothing is behind it") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val viewpoint = looking(Pga3dPoint(0, 0, 0), 64, 64)
      val at = ahead(10)
      add(scene, TestShapes.wall(2), paint("in the air", green), at)
      assert(drawn(scene, viewpoint).nits(32, 32).g > glow * 0.99)
    }
    withScene(dark, new OneVersion(0)) { scene =>
      val viewpoint = looking(Pga3dPoint(0, 0, 0), 64, 64)
      val at = ahead(10)

      // a film in the plane of the wall, turned away from the eye so that two pixels are many steps of depth
      val turned = Placement(at.pose.geometric(Pga3dRotor(s = Math.cos(0.4), xy = 0, xz = Math.sin(0.4), yz = 0)))
      add(scene, TestShapes.wall(100), glowing("house", color = LinearColor.black).copy(doubleSided = true), turned)
      add(scene, TestShapes.wall(100), paint("paint", red).copy(doubleSided = true), turned)
      add(scene, TestShapes.wall(100), glowing("film", MaterialState.Blended, blue).copy(opacity = 0.5, doubleSided = true), turned)
      val seen = drawn(scene, viewpoint)
      for (x <- ArraySeq(4, 32, 60); y <- ArraySeq(4, 60)) {
        val nits = seen.nits(x, y)
        assert(Math.abs(nits.r / glow - 0.5) < 0.01 && Math.abs(nits.b / glow - 0.5) < 0.01, s"$x, $y: $nits")
      }
    }
  }

  deviceTest("a marking has its finest version at any distance, and so none that switches") {
    val rule = new SomeSwitching
    rule.share = 1
    val ground = MeshShapes.terrain(cells = 32, minX = -20, minZ = 100, side = 40, (x, z) => 0.3 * Math.sin(x) * Math.cos(z))
    withScene(dark, rule) { scene =>
      val versions = SwitchShapes.rock().root.parts(0).mesh
      assert(versions.lods.size > 3)
      val places = FlatArray.from(ArraySeq.tabulate(30)(i => TestScenes.at(4.0 * (i % 6) - 10, 0, 40 + 5 * i)))
      scene.add(scene.load(Model(versions, paint("rock", opacity = 0.5))), places)
      withDraws(dark) { draws =>
        val seen = drawn(scene, looking(eye, 300, 200))
        assert(seen.all.count(seen.nits(_, _).r > 0) > 200)
        requireEqual(seen, plain(draws, scene, looking(eye, 300, 200)), "the finest one")
      }
    }
  }

  displaysTest("on hills with versions of their own little of the markings is lost and little shines through") {
    withScope { scope =>
      val ground = new MarkedGround(metresAbove = 0.01)
      val viewpoint = TestCameras.cockpit(MarkedGround.driver(0), 640, 360)

      def shown(isGround: Boolean, state: MaterialState | Null): HdrTestPixels = withScene(dark, new LodByError(pixels = 1), MarkedGround.types*) { scene =>
        if (isGround) scene.add(scene.load(ground.ground), Pga3dMotor.id)
        if (state != null) scene.add(scene.load(ground.markings(state, shift = 0)), Pga3dMotor.id)
        scene.add(scene.load(MarkedGround.box), FlatArray.from(ground.things))
        drawn(scene, viewpoint)
      }

      val (bare, alone) = (shown(isGround = true, null), shown(isGround = false, MaterialState.Marking()))
      val (markings, blended) = (new MarkingMeasure, new MarkingMeasure)
      markings.add(bare, alone, shown(isGround = true, MaterialState.Marking()))
      blended.add(bare, alone, shown(isGround = true, MaterialState.Blended))
      info(s"$markings\nblended: $blended")
      assert(markings.lostShares.zip(Seq(0.001, 0.001, 0.01, 0.05, 0.2)).forall(_ < _))
      assert(blended.lostShares(3) > 0.1)
      assert(markings.throughThingsShare < 0.01)
    }
  }
}
