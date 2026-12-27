package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*

import scala.collection.immutable.ArraySeq

class SceneBallSuite extends SceneSuite {
  deviceTest("the ball of a node holds what is drawn at it and below it, where it stands now, hidden too, each stand by itself; without a mesh there is none") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val sphere = MeshPart(TestShapes.sphere(rings = 32), Material("paint"))
      val wheel = Node("wheel", Placement.at(3, 0, 0), ArraySeq(sphere), ArraySeq.empty)
      val empty = Node("mark", Placement.at(100, 0, 0), ArraySeq.empty, ArraySeq.empty)
      val car = scene.add(scene.load(new Model(Node("car", Placement.id, ArraySeq(sphere), ArraySeq(wheel, empty)), ArraySeq.empty)),
        FlatArray.from(ArraySeq(Placement.at(0, 0, 10), Placement.at(0, 50, 10))))

      def requireBall(node: SceneNode, stand: Int, center: Pga3dPoint, radius: Double): Unit = {
        val ball = scene.ballOf(node, stand).nn
        assert((ball.center - center).norm < 0.01 && ball.r >= radius - 1e-3 && ball.r < 1.03 * radius, ball)
      }

      requireBall(car, 0, Pga3dPoint(1.5, 0, 10), 2.5)
      requireBall(car, 1, Pga3dPoint(1.5, 50, 10), 2.5)
      scene.show(car, isShown = false)
      scene.move(car.node("wheel"), Placement.at(5, 0, 0))
      requireBall(car.node("wheel"), 0, Pga3dPoint(5, 0, 10), 1)
      assert(scene.ballOf(car.node("mark")) == null)
      assertThrows[IllegalArgumentException](scene.ballOf(car, stand = 2))
    }
  }
}
