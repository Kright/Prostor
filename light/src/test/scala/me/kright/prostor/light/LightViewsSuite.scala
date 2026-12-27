package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{Camera, DirectionalLight, TestCameras, ViewGroup, Viewpoint}
import me.kright.prostor.light.LitFloor.{above, spot}
import me.kright.prostor.model.{Node, Placement}
import me.kright.prostor.scene.{SceneSuite, SceneView, ViewTestPixels}
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What a view of a scene tells of maps and lamps. */
class LightViewsSuite extends SceneSuite {
  private val side = 400

  private def withFloor(suns: ArraySeq[DirectionalLight], settings: LightSettings = LightSettings())(body: LitFloor => Unit)(using VulkanDevice): Unit =
    Using.resource(new LitFloor(glsl, new TestSuns(suns), settings, side)) { floor =>
      floor.scene.views.prepare(ArraySeq.empty)
      body(floor)
    }

  /** the numbers of a place of the floor */
  private def told(floor: LitFloor, view: SceneView, viewpoint: Viewpoint)(using VulkanDevice): (Double, Double) => ArraySeq[Double] = {
    floor.view = view
    floor.frame(viewpoint)
    val camera = viewpoint.groups(0).cameras(0)
    val numbers = ViewTestPixels.of(floor.scene.views.numbers.nn)
    (x, z) => {
      val at = TestCameras.pictured(camera, Pga3dPoint(x, 0, z))
      ArraySeq.tabulate(4)(numbers((at.x * side).toInt, (at.y * side).toInt, _))
    }
  }

  deviceTest("the level of the sun's shadow grows with the way to the eye, and there is none past the last") {
    val sun = SunShadows(side = 1024, levels = 3, nearest = 2)
    withFloor(ArraySeq(TestSuns.sun(Pga3dVector(0.1, 1, 0.2))), LightSettings(sun = sun)) { floor =>
      val eye = Pga3dPoint(0, 1, 0)
      val camera = Camera(eye, Pga3dVector(0, -0.2, 1).normalizedByNorm, up = Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(fovY = 1.6, aspect = 1))
      val at = told(floor, SceneView.SunMaps, Viewpoint(eye, ArraySeq(ViewGroup(camera, x = 0, y = 0, side, side))))
      def half(level: Int): Double = sun.nearest * Math.pow(3, level)
      val seen = for (tenths <- 12 to 130) yield {
        val z = 0.1 * tenths
        val found = at(0, z)
        val (level, ofBoxes, none, covered) = (found(0), found(1), found(2), found(3))
        assert(ofBoxes == 0 && covered == 1 && none == 0, s"at $z: $found")
        val away = Math.hypot(1, z)
        val least = (0 until 3).indexWhere(half(_) >= away / Math.sqrt(3))
        val most = (0 to 3).indexWhere(0.45 * half(_) >= away)
        assert(level >= least - 1e-3 && level <= most + 1e-3, s"$z m away: $level, and it is from $least to $most")
        level
      }
      assert(seen.min == 0 && seen.max == 2 && seen == seen.sorted)
      assert(at(0, 30) == ArraySeq(0.0, 0.0, 1.0, 1.0))
    }
  }

  deviceTest("a precise box is told of where it is, and without a sun there is no map") {
    val sun = ArraySeq(TestSuns.sun(Pga3dVector(0.1, 1, 0.2)))
    withFloor(sun) { floor =>
      val car = floor.add(Node("car", Placement.id, ArraySeq(floor.box("car", Pga3dPoint(-1, 0, 0.5), Pga3dPoint(1, 0.1, 1))), ArraySeq.empty), Placement.at(3, 0, 0))
      floor.lights.addPreciseBox(car, Pga3dAABB(Pga3dPoint(-1, -1, -1), Pga3dPoint(1, 1, 1)))
      floor.frame()
      val at = told(floor, SceneView.SunMaps, floor.viewpoint)
      assert(at(3, 0) == ArraySeq(0.0, 1.0, 0.0, 1.0), at(3, 0))
      assert(at(-3, 0)(1) == 0 && at(-3, 0)(2) == 0)
    }
    withFloor(ArraySeq.empty) { floor =>
      assert(told(floor, SceneView.SunMaps, floor.viewpoint)(0, 0) == ArraySeq(0.0, 0.0, 1.0, 1.0))
    }
  }

  deviceTest("as many lamps are told of as are gone through for a place") {
    withFloor(ArraySeq.empty) { floor =>
      assert(told(floor, SceneView.Lamps, floor.viewpoint)(0, 0) == ArraySeq(0.0, 0.0, 0.0, 1.0))
      def post(place: Placement): Unit = {
        val _ = floor.lights.add(spot.copy(reach = 6), floor.add(Node("post", Placement.id, ArraySeq.empty, ArraySeq.empty), place))
      }
      for (_ <- 0 until 3) post(above(6, 0))
      post(above(-6, 0))
      val at = told(floor, SceneView.Lamps, floor.viewpoint)
      assert(at(6, 0).head == 3 && at(-6, 0).head == 1 && at(-6, 9).head == 0, s"${at(6, 0)}, ${at(-6, 0)}, ${at(-6, 9)}")
    }
  }
}
