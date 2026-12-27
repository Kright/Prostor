package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.{Camera, TestCameras, ViewGroup, Viewpoint}
import me.kright.prostor.scene.cull.BlendedOrder
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class BlendedOrderSuite extends AnyFunSuite {
  private def centers(random: Random, count: Int, around: Pga3dPoint, limit: Double): FlatArray[Pga3dPoint] = {
    FlatArray.from(ArraySeq.fill(count)(around + TestCameras.vector(random, limit)))
  }

  private def orderOf(objects: FlatArray[Pga3dPoint], eye: Pga3dPoint): Seq[Int] = {
    val order = new BlendedOrder
    order.sort(objects, eye)
    (0 until order.size).map(order(_))
  }

  test("from the farthest to the nearest, of equally far ones the lower number first") {
    val objects = FlatArray.from(ArraySeq(Pga3dPoint(0, 0, 5), Pga3dPoint(3, 0, 0), Pga3dPoint(0, 5, 0), Pga3dPoint(0, 0, 0), Pga3dPoint(-9, 0, 0), Pga3dPoint(-5, 0, 0)))
    assert(orderOf(objects, eye = Pga3dPoint(0, 0, 0)) == Seq(4, 0, 2, 5, 1, 3))
  }

  test("random objects against a sort of their distances, 100 km from zero too; the same object is used for more and for fewer") {
    val order = new BlendedOrder
    for (seed <- 0 until 100) {
      val random = new Random(seed)
      val eye = Pga3dPoint(0, 0, 0) + TestCameras.vector(random, if (seed % 2 == 0) 1 else 1e5)
      val objects = centers(random, count = random.nextInt(3000), eye, limit = 500)
      order.sort(objects, eye)
      val expected = (0 until objects.size).sortBy(i => -(objects(i) - eye).norm.toFloat)
      assert((0 until order.size).map(order(_)) == expected)
    }
  }

  test("three monitors of one head have one order, where depths would give three") {
    val random = new Random(5)
    val car: Pga3dMotor = Pga3dTranslator.addVector(TestCameras.vector(random, 1e4)).geometric(TestCameras.rotor(random))
    val head = car.sandwich(Pga3dPoint(0.1, 0.05, -0.1)).toPointUnsafe
    val viewpoint = Viewpoint(head, TestCameras.monitors.zipWithIndex.map { (monitor, i) =>
      ViewGroup(Camera.through(car.sandwich(monitor), head), x = i * 2560, y = 0, width = 2560, height = 1440)
    })
    val objects = centers(random, count = 1000, head, limit = 100)

    val orders = viewpoint.groups.map(group => orderOf(objects, BlendedOrder.eyeOf(group)))
    assert(orders.distinct.size == 1)
    val byDepth = viewpoint.groups.map { group =>
      val forward = group.cameras(0).forward
      (0 until objects.size).sortBy(i => { val to = objects(i) - head; -(to.x * forward.x + to.y * forward.y + to.z * forward.z) })
    }
    assert(byDepth.distinct.size == 3)
  }

  test("two eyes are ordered from the middle between them") {
    val eyes = ArraySeq(-0.03, 0.03).map(x => Camera(Pga3dPoint(100_000 + x, 1.7, 3), Pga3dVector(0, 0, 1), Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(1.0, 1.0)))
    val middle = BlendedOrder.eyeOf(ViewGroup(eyes, x = 0, y = 0, width = 100, height = 100))
    assert((middle - Pga3dPoint(100_000, 1.7, 3)).norm < 1e-10)
  }
}
