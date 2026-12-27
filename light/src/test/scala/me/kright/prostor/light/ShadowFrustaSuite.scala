package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.TestCameras
import me.kright.prostor.light.LitFloor.{above, down, spot}
import me.kright.prostor.model.{Node, Placement}
import me.kright.prostor.scene.{SceneNode, SceneSuite, SceneView, ViewTestPixels}
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What a program is told of the maps of shadows. */
class ShadowFrustaSuite extends SceneSuite {
  private val side = 400
  private val post = Node("post", Placement.id, ArraySeq.empty, ArraySeq.empty)

  private def withFloor(sun: Pga3dVector | Null = null, settings: LightSettings = LightSettings())(body: LitFloor => Unit)(using VulkanDevice): Unit =
    Using.resource(new LitFloor(glsl, new TestSuns(if (sun == null) ArraySeq.empty else ArraySeq(TestSuns.sun(sun))), settings, side))(body)

  private def isNear(a: Pga3dPoint, b: Pga3dPoint, within: Double = 1e-3): Boolean = (a - b).norm < within

  deviceTest("the squares of the levels are where the colours of their view change") {
    val shadows = SunShadows(side = 1024, levels = 3, nearest = 2)
    withFloor(sun = Pga3dVector(0.4, 1, 0.3), LightSettings(sun = shadows)) { floor =>
      val eye = Pga3dPoint(0.3, 60, 0.2)
      floor.scene.views.prepare(ArraySeq.empty)
      floor.view = SceneView.SunMaps
      // the light goes past the eye to the floor far from it
      val low = floor.viewpoint.copy(position = Pga3dPoint(0.3, 1.4, 0.2))
      assert(floor.maps.sunFrusta(eye).isEmpty)
      floor.frame(low)
      val levels = floor.maps.sunFrusta(low.position)
      assert(levels.map(_.name) == ArraySeq("the sun, level 0", "the sun, level 1", "the sun, level 2") && levels.forall(_.side == 1024))
      val numbers = ViewTestPixels.of(floor.scene.views.numbers.nn)
      def levelAt(place: Pga3dPoint): Double = {
        val at = TestCameras.pictured(floor.viewpoint.groups(0).cameras(0), place)
        numbers((at.x * side).toInt, (at.y * side).toInt, 0)
      }
      for (i <- 0 until 2) {
        val square = levels(i).at(0)
        assert(square.forall(corner => Math.abs(corner.y) < 1e-9))
        val middle = square(0) + (square(2) - square(0)) * 0.5
        for (k <- 0 until 4) {
          val edge = square(k) + (square((k + 1) % 4) - square(k)) * 0.4
          def level(share: Double): Double = levelAt(middle + (edge - middle) * share)

          if (Math.abs(edge.x) < 9 && Math.abs(edge.z) < 9) {
            assert(level(0.85) == i && level(0.95) > i && level(0.95) < i + 1 && level(1.04) == i + 1, s"level $i, side $k: ${level(0.85)} ${level(0.95)} ${level(1.04)}")
          }
        }
      }
    }
  }

  deviceTest("a lamp is told of with the side of its map and where that looks, one that shines through all is not") {
    withFloor() { floor =>
      floor.frame()
      assert(floor.maps.lampFrusta.isEmpty && floor.maps.sunFrusta(Pga3dPoint(0, 1, 0)).isEmpty && floor.maps.boxFrusta.isEmpty)
      val lamp = floor.lights.add(spot, floor.add(post, down, above(6, 0)))
      floor.lights.add(Lamp(Beam.point(100), LampColor.white, reach = 10), Placement.at(-5, 3, 0))
      floor.lights.add(spot, above(0, 6)).castsShadow = false
      floor.frames(3)
      val (first, second, bulb) = floor.maps.lampFrusta match {
        case ArraySeq(first, second, bulb) => (first, second, bulb)
        case others => fail(others.toString)
      }
      assert(first.name == "post, place 0" && second.name == "post, place 1" && isNear(second.place, Pga3dPoint(6, 5, 0)))
      assert(first.side == floor.maps.lamps.nn.lamps(0).shown.side && first.side >= 64)
      val half = 5 * Math.tan(0.45)
      for (corner <- second.at(0)) assert(Math.abs(Math.abs(corner.x - 6) - half) < 0.01 && Math.abs(Math.abs(corner.z) - half) < 0.01 && Math.abs(corner.y) < 1e-6, corner)
      assert(bulb.corners.map(_ - bulb.place).forall(way => Seq(way.x, way.y, way.z).forall(metres => Math.abs(Math.abs(metres) - 10) < 1e-6)) && bulb.corners.distinct.size == 8)

      lamp.factor = 0
      floor.frames(70)
      assert(floor.maps.lampFrusta.map(_.place) == ArraySeq(bulb.place))
    }
  }

  deviceTest("a headlamp is told of with the window of its beam, each side where it was asked for and past it by half a texel of its picture") {
    withFloor() { floor =>
      val (left, right, bottom, top) = (0.5, 0.2, 0.3, 0.05)
      floor.lights.add(Lamp(Beam.window(_ => 100, left, right, bottom, top, columns = 256), LampColor.white, reach = 10), Placement.at(0, 2, 0))
      floor.frames(3)
      val frustum = floor.maps.lampFrusta(0)
      val far = frustum.corners.map(_ - frustum.place).filter(_.z > 1)
      assert(far.size == 4 && far.forall(way => Math.abs(way.z - 10) < 1e-6))
      val half = (Math.tan(left) + Math.tan(right)) / 256 / 2
      for ((metres, asked) <- Seq(far.map(_.x).max -> left, -far.map(_.x).min -> right, far.map(_.y).max -> top, -far.map(_.y).min -> bottom)) {
        val past = metres / 10 - Math.tan(asked)
        assert(past > 0.5 * half && past < 2 * half, s"$asked: $past, half a texel is $half")
      }
    }
  }

  deviceTest("a lamp that waits for its map or has none for lack of memory is told of where it would look, without a side") {
    withFloor(settings = LightSettings(lamps = LampShadows(megabytes = 8))) { floor =>
      val many = ArraySeq.tabulate(500)(i => above(0.4 * (i % 25) - 5, 0.5 * (i / 25) - 5))
      floor.lights.add(Lamp(Beam.point(100), LampColor.white, reach = 3), floor.add(post, many*))
      floor.frames(10)
      val report = floor.maps.lamps.nn.report
      val frusta = floor.maps.lampFrusta
      assert(report.withoutMap > 0 && frusta.size == 500 && frusta.count(_.side == 0) >= report.withoutMap)
      for ((frustum, place) <- frusta.zip(many)) {
        assert(isNear(frustum.place, place.pose.origin) && Math.abs((frustum.corners(7) - frustum.place).norm - 3 * Math.sqrt(3)) < 1e-6, frustum)
      }
    }
  }

  deviceTest("precise boxes are told of as they stand, with the side of their map") {
    withFloor(sun = Pga3dVector(0.1, 1, 0.2)) { floor =>
      val place = Placement.at(3, 0.5, 1, yaw = 0.6)
      val car: SceneNode = floor.add(Node("car", Placement.id, ArraySeq(floor.box("car", Pga3dPoint(-1, 0, 0.5), Pga3dPoint(1, 0.1, 1))), ArraySeq.empty), place)
      val box = Pga3dAABB(Pga3dPoint(-1, -0.5, -2), Pga3dPoint(1, 1, 2))
      val placed = floor.lights.addPreciseBox(car, box)
      floor.frames(2)
      val told = floor.maps.boxFrusta
      assert(told.size == 1 && told(0).name == "precise box of car" && ArraySeq(told(0).side) == floor.maps.precise.nn.sides)
      val corners = for (x <- ArraySeq(-1.0, 1.0); y <- ArraySeq(-0.5, 1.0); z <- ArraySeq(-2.0, 2.0)) yield place(Pga3dPoint(x, y, z))
      assert(corners.forall(corner => told(0).corners.exists(isNear(_, corner))))
      placed.isOn = false
      floor.frame()
      assert(floor.maps.boxFrusta.isEmpty)
    }
  }
}
