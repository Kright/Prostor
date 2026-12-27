package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.{ImportSettings, MeshShapes, ModelImport}
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuAddress

import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq

/** what the physics of a game knows */
final class CarState(var pose: Pga3dMotor, var wheelPose: Pga3dMotor, var isBraking: Boolean) {
  def headPosition: Pga3dPoint = pose.sandwich(Pga3dPoint(0.1, 0.05, -0.1)).toPointUnsafe
}

final case class Monitor(screen: Pga3dRectangle, x: Int, width: Int, height: Int)


class SceneReadmeSuite extends SceneSuite, ReadmeListings {
  private val (sky, ground, sun) = (daylight.sky, daylight.ground, daylight.sun)

  test("the example of a scene is that of DESIGN.md") {
    requireListed("scene.load(carModel)", "DESIGN.md")
  }

  /** boxes and wheels before the monitors, a brake lamp among them */
  private def carModel: Model = {
    val wheels = ArraySeq("wheel_fl", "wheel_fr").zipWithIndex.map { (name, i) =>
      Node(name, TestScenes.at(1.4 - 2.8 * i, -0.4, 3), ArraySeq(MeshPart(TestShapes.wall(0.6), Material("rubber", doubleSided = true))), ArraySeq.empty)
    }
    val lamp = Node("lamp", TestScenes.at(0, 0.3, 3), ArraySeq(MeshPart(TestShapes.wall(0.3), glowing("brake", color = LinearColor(9, 0, 0)))), ArraySeq.empty)
    new Model(Node("car", Placement.id, ArraySeq.empty, wheels :+ lamp), ArraySeq.empty)
  }

  private def treeModel(using VulkanDevice): Model = {
    val leaves = MeshPart(MeshShapes.leaves(400), Material("leaves", MaterialState.CutOut(0.5), doubleSided = true, baseColor = LinearColor(0.2, 0.5, 0.1)))
    val trunk = MeshPart(MeshShapes.beveledPost(width = 0.3, length = 3, bevel = 0.05, cells = 8), Material("bark", baseColor = LinearColor(0.3, 0.2, 0.1)))
    val crown = Node("crown", TestScenes.at(-2, 2, -2), ArraySeq(leaves), ArraySeq.empty)
    val model = new Model(Node("tree", Placement.id, ArraySeq(trunk), ArraySeq(crown)), ArraySeq.empty)
    ModelImport.prepare(model, ForkJoinPool.commonPool, ImportSettings(compress = device.has(VulkanFeature.TextureCompressionBc)))
  }

  private def myOwnPass(list: VulkanCommandList, views: GpuAddress[GpuView], picture: HdrPicture): Unit = {
    assert(views.bits != 0)
    list.render(picture.kept)(_ => ())
  }

  displaysTest("a car with a wheel and a brake lamp drives through a forest of ten thousand trees, seen on three monitors") {
    withScope { scope =>
      val trees = FlatArray.from(ArraySeq.tabulate(10_000)(i => TestScenes.at(6 * (i % 100) - 300, -1, 6 * (i / 100) + 5)))
      val state = new CarState(Pga3dMotor.id, TestScenes.at(1.4, -0.4, 3).pose, isBraking = true)
      val monitors = TestCameras.monitors.zipWithIndex.map((screen, i) => Monitor(screen, x = 320 * i, width = 320, height = 200))
      val picture = scope(new HdrPicture("main", width = 960, height = 200))
      val frames = scope(new VulkanFrames())

      val scene = scope(new Scene(glsl, PlainEnvironment(sky, ground, sun), HdrPicture.formats(samples = 4), LodByError(pixels = 1.0)))
      val carLoaded = scope(scene.load(carModel))
      val car = scene.add(carLoaded, state.pose)
      val wheel = car.node("wheel_fl")
      val brake = carLoaded.material("brake")
      val forest = scene.add(scope(scene.load(treeModel)), trees)

      def frame(): HdrTestPixels = {
        frames.await()
        scene.move(car, state.pose)
        scene.move(wheel, state.wheelPose)
        scene.emit(car, if (state.isBraking) 1 else 0, brake)
        val head = state.headPosition
        val viewpoint = Viewpoint(head, monitors.map(m => ViewGroup(Camera.through(state.pose.sandwich(m.screen), head), m.x, 0, m.width, m.height)))
        frames.frame { list =>
          val seen = scene.select(list, viewpoint)
          val draws = scene.prepass(list, seen, picture)
          scene.opaque(list, draws)
          myOwnPass(list, draws.views(0), picture)
          scene.blended(list, draws)
          picture.resolve(list)
        }
        HdrTestPixels.of(picture)
      }

      def isLit(seen: HdrTestPixels): Boolean = seen.all.exists((x, y) => seen.nits(x, y).r > 4 * seen.nits(x, y).g)

      val still = frame().save("readme")
      assert(isLit(still))
      val again = frame()
      requireEqual(still, again, "nothing has moved")
      state.wheelPose = state.wheelPose.geometric(TestCameras.rotor(new scala.util.Random(1)))
      state.isBraking = false
      val turned = frame()
      assert(!isLit(turned) && differing(still, turned).size > 100)
      state.pose = Pga3dTranslator.addVector(Pga3dVector(0, 0, 3)).toMotor
      assert(differing(turned, frame()).size > 960 * 200 / 10)
      assert(forest.standCount == 10_000 && scene.roots.size == 2)
    }
  }
}
