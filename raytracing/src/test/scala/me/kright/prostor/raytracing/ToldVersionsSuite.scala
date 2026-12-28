package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.Material
import me.kright.prostor.scene.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.*

import java.lang.foreign.Arena
import scala.util.Using

/** What maps of shadows are told of things that wait for a structure in another version. */
class ToldVersionsSuite extends FollowedSceneSuite {
  private val paint = Material("paint", roughness = 0.1)

  private def from(z: Double): Viewpoint = looking(Pga3dPoint(0, 0, z), width = 640, height = 400)

  private def addCar(scene: Scene, seed: Int, x: Double, z: Double): SceneNode = scene.add(scene.load(TestCars.model(paint, seed)(using Arena.ofAuto())), at(x, 0, z))

  private def withMap(lods: LodRule[?], inFlight: Int = 0)(body: (FollowedScene, KeptVersions) => Unit)(using VulkanDevice): Unit = withFollowed(lods) { followed =>
    Using.resource(new KeptVersions(followed, inFlight))(body(followed, _))
  }

  deviceTest("a thing that stands is told of in the frame in which it gets the version it has waited for, and never without need") {
    for (budget <- Seq(130_000, 1); inFlight <- Seq(0, 2)) {
      val lods = new OneVersion(2)
      withMap(lods, inFlight) { (followed, map) =>
        followed.rays.settings = RaySettings(trianglesAFrame = budget)
        for (i <- 0 until 3) addCar(followed.scene, seed = i, x = 3, z = 9 * i)
        val eye = from(0)
        map.settle(eye)
        lods.wanted = 0
        val told = for (i <- 0 until 40) yield {
          assert(map.frame(eye).isEmpty, s"frame $i, a budget of $budget, $inFlight frames in flight")
          map.toldCount
        }
        assert(told.sum == 24 && told.last == 0, told)
        if (budget == 1) assert(told.max == 1)
      }
    }
  }

  deviceTest("rays that are switched off while things wait give them their versions, and maps are told") {
    val lods = new OneVersion(2)
    withMap(lods) { (followed, map) =>
      followed.rays.settings = RaySettings(trianglesAFrame = 1)
      addCar(followed.scene, seed = 0, x = 3, z = 5)
      map.settle(from(0))
      lods.wanted = 0
      for (_ <- 0 until 5) assert(map.frame(from(0)).isEmpty)
      followed.rays.settings = RaySettings(perPixel = 0)
      assert(map.frame(from(0)).isEmpty && map.toldCount > 0)
    }
  }

  deviceTest("one that comes as the version it needs is built ahead for another is told of a few frames later") {
    def far(frame: Int): Viewpoint = from(-60 + 0.1 * frame)
    /** @param comes the frame in which a second car comes, nearer than the first one; the eye stands from then on */
    def buildsAt(comes: Int): Int = {
      var built = -1
      withMap(new LodByError(pixels = 1, band = 0), inFlight = 2) { (followed, map) =>
        val scene = followed.scene
        val model = scene.load(TestCars.model(paint, seed = 0)(using Arena.ofAuto()))
        scene.add(model, at(3, 0, 0))
        map.settle(far(0))
        for (i <- 1 until comes if built < 0) {
          map.frame(far(i))
          if (!followed.rays.structures.nn.bottoms.lastBuilt.isEmpty) built = i
        }
        if (built < 0) {
          val second = scene.add(model, at(-3, 0, -8))
          for (_ <- 0 until 7) map.frame(far(comes))
          val slots = followed.slots(scene.objectsTaken).filter(scene.tables.objects.partAt(_).nn.node.root eq second)
          for (i <- 0 until 10) assert(!map.frame(far(comes)).exists(slots.contains), s"it comes in the frame $comes")
        }
      }
      built
    }

    val built = buildsAt(comes = Int.MaxValue)
    assert(built > 5)
    for (before <- 0 to 4) assert(buildsAt(comes = built - before) == -1)
  }

  deviceTest("on the way past cars nothing is drawn anew for structures that are built ahead of their need") {
    withMap(new LodByError(pixels = 1, band = 0.3)) { (followed, map) =>
      for (i <- 0 until 6) addCar(followed.scene, seed = i, x = 3, z = 9 * i)
      map.settle(from(-60))
      val before = followed.rays.structures.nn.bottoms.count
      var told = 0
      for (i <- 0 until 600) {
        map.frame(from(-60 + 0.15 * i))
        told += map.toldCount
      }
      assert(followed.rays.structures.nn.bottoms.count > before + 40 && told == 0)
    }
  }
}
