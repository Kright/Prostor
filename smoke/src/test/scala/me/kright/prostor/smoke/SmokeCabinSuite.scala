package me.kright.prostor.smoke

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.SkyQuestion
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class SmokeCabinSuite extends VulkanGlslSuite {
  private val eye = Pga3dPoint(203.3, 1.4, -541.9)
  private val display = TestSmoke.display(eye)
  private val box = Pga3dAABB(Pga3dPoint(-0.8, -0.5, -1.2), Pga3dPoint(0.8, 0.6, 1.2))
  /** 0.35 a metre in the middle */
  private val cloud = TestPuffs.puff(eye + Pga3dVector(0, 0, 4), radius = 7, amount = 0.35 * Puff.volume * 7 * 7 * 7)

  private def at(aside: Double, ahead: Double, yaw: Double): Pga3dMotor = {
    Pga3dTranslator.addVector(eye + Pga3dVector(aside, 0, ahead) - Pga3dPoint(0, 0, 0)).geometric(Pga3dRotor(Math.cos(yaw / 2), 0, Math.sin(yaw / 2), 0))
  }

  /** the way through the cloud but for what of it is in the cabins, by the sum of 4000 pieces */
  private def depth(way: SkyQuestion, from: Pga3dPoint, cabins: ArraySeq[Pga3dMotor]): Double = {
    val step = way.metres / 4000.0
    (0 until 4000).map { i =>
      val point = from + way.direction * ((i + 0.5) * step)
      val isIn = cabins.exists { pose =>
        val inside = pose.reverse.sandwich(point).toPointUnsafe
        inside.x > box.min.x && inside.x < box.max.x && inside.y > box.min.y && inside.y < box.max.y && inside.z > box.min.z && inside.z < box.max.z
      }
      val share = Math.max(1 - (point - cloud.center).normSquare / 49, 0)
      if (isIn) 0 else 0.35 * share * share * step
    }.sum
  }

  private def withCabins(poses: ArraySeq[Pga3dMotor])(body: (TestSmoke, SmokeMotion) => Unit)(using VulkanDevice): Unit = withScope { scope =>
    val motion = TestPuffs.motion(TestPuffs.smooth, ArraySeq(cloud))
    for (pose <- poses) motion.body(box, cabin = box).move(pose, Pga3dVector.zero)
    body(scope(new TestSmoke(motion, glsl)), motion)
  }

  private def requireExact(smoke: TestSmoke, cabins: ArraySeq[Pga3dMotor], ways: ArraySeq[SkyQuestion], error: Double): Unit = {
    val errors = for ((found, way) <- smoke.left(display, ways).map(_.y).zip(ways)) yield
      Math.abs(found - Math.exp(-depth(way, display.origin + way.place, cabins)))
    info(f"off by ${errors.max}%.3f at most")
    assert(errors.max < error)
  }

  private val ways = for (right <- ArraySeq(-0.4, -0.1, 0.0, 0.25); up <- ArraySeq(-0.2, 0.0, 0.15); metres <- ArraySeq(0.5, 0.9, 3.0, 6.0, 40.0)) yield
    TestSmoke.way(display, right, up, metres)

  deviceTest("an eye in a cabin amid smoke sees it from the walls on") {
    val own = ArraySeq(at(0.2, 0.3, yaw = 0.4))
    withCabins(own) { (smoke, motion) =>
      requireExact(smoke, own, ways, error = 0.04)
      val inside = smoke.left(display, ArraySeq(TestSmoke.way(display, 0, 0, 0.7))).head.y
      motion.air.bodies.head.close()
      motion.advance(0)
      val without = smoke.left(display, ArraySeq(TestSmoke.way(display, 0, 0, 0.7))).head.y
      assert(inside > 0.999 && without < 0.9, s"$inside $without")
    }
  }

  deviceTest("the cabin of another car has no smoke either, and only the two nearest are asked") {
    val cars = ArraySeq(at(0.2, 0.3, yaw = 0.4), at(-0.5, 5, yaw = -0.7))
    withCabins(at(1, 9, yaw = 0) +: cars)((smoke, _) => requireExact(smoke, cars, ways, error = 0.04))
  }

  deviceTest("a way that begins elsewhere, that of a mirror, finds the cabin as empty as cells can be") {
    val cars = ArraySeq(at(0, 5, yaw = 0))
    val across = ways.filter(_.metres > 30).map(way => way.copy(place = way.place + Pga3dVector(0.5, 0, 0)))
    withCabins(cars)((smoke, _) => requireExact(smoke, cars, across, error = 0.06))
  }
}
