package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Ways that do not begin at the eye. */
class SmokeAlongSuite extends VulkanGlslSuite {
  private val eye = Pga3dPoint(203.3, 1.4, -541.9)
  /** of a mirror */
  private val glass = eye + Pga3dVector(-0.9, -0.2, 0.6)
  private val display = TestSmoke.display(eye)
  private val sunlit = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2000, 2000, 2000),
    DirectionalLight(Pga3dVector(0.5, 0.6, -0.6).normalizedByNorm, Illuminance(60_000, 58_000, 50_000)))

  /** a display at the glass, which looks back */
  private val there = {
    val pose = Pga3dTranslator.addVector(glass - Pga3dPoint(0, 0, 0)).geometric(Pga3dRotor.rotation(Pga3dVector(0, 0, 1), Pga3dVector(0.01, 0, -1).normalizedByNorm))
    Viewpoint(glass, ArraySeq(ViewGroup(Camera(pose, fovY = 1, aspect = 1.6), x = 0, y = 0, width = 1280, height = 800)))
  }

  private def ways(from: Viewpoint, metres: Double): ArraySeq[SkyQuestion] = {
    for (right <- ArraySeq.tabulate(12)(i => 0.08 * i - 0.44); up <- ArraySeq(-0.06, 0.0, 0.08, 0.16)) yield
      SkyQuestion(Pga3dVector(right, up, -1).normalizedByNorm, place = glass - from.origin, metres = metres.toFloat)
  }

  private def mean(values: ArraySeq[Double]): Double = values.sum / values.size

  private def meanDifference(pairs: ArraySeq[(Double, Double)]): Double = mean(pairs.map((a, b) => Math.abs(a - b)))

  private def cloud(scope: CloseableScope, kind: SmokeKind, seed: Int = 5)(using VulkanDevice): TestSmoke = {
    val random = new Random(seed)
    val puffs = ArraySeq.fill(30) {
      val radius = random.between(1.5, 2.5)
      TestPuffs.puff(eye + Pga3dVector(random.between(-7.0, 7.0), random.between(-0.5, 2.0), random.between(-20.0, -6.0)), radius, amount = 0.8 * radius * radius, random)
    }
    scope(new TestSmoke(TestPuffs.motion(kind, puffs), glsl, sunlit))
  }

  /** of a place seen from the glass, by the march and by the map of a viewpoint there */
  private def leftOf(smoke: TestSmoke, metres: Double)(using VulkanDevice): ArraySeq[(Double, Double)] =
    smoke.left(display, ways(display, metres)).map(_.y).zip(smoke.left(there, ways(there, metres)).map(_.y))

  private def givenOf(smoke: TestSmoke, metres: Double)(using VulkanDevice): ArraySeq[(Double, Double)] =
    smoke.given_(display, ways(display, metres)).map(_.y).zip(smoke.given_(there, ways(there, metres)).map(_.y))

  deviceTest("smoke without billows behind the eye is seen from a glass beside it as a viewpoint at the glass has it, before a thing in it and as far as the sky") {
    withScope { scope =>
      val smoke = cloud(scope, TestPuffs.smooth)
      val sky = scope(new EnvironmentAsker(glsl, smoke.environment, EnvironmentAsker.radiance))
      for (metres <- ArraySeq(12.0, 200.0)) {
        val (left, light) = (leftOf(smoke, metres), givenOf(smoke, metres))
        val (errorOfLeft, errorOfGiven) = (meanDifference(left), meanDifference(light) / mean(light.map(_._2)))
        info(f"$metres%.0f m: left ${left.map(_._2).min}%.2f to ${left.map(_._2).max}%.2f, off by $errorOfLeft%.3f; given off by $errorOfGiven%.3f")
        assert(left.map(_._2).min < 0.6 && errorOfLeft < 0.08 && errorOfGiven < 0.14, "cells of the world against the finer map of a viewpoint: 0.056 and 0.098 when measured")
      }
      val seen = sky.askFrom(ArraySeq(display), ways(display, 0)).head.map(_.y).zip(sky.askFrom(ArraySeq(there), ways(there, 0)).head.map(_.y))
      val error = meanDifference(seen) / mean(seen.map(_._2))
      info(f"the sky off by $error%.3f")
      assert(error < 0.08, "the same cells against the map: 0.061 when measured")

      val clear = scope(new EnvironmentAsker(glsl, scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, ArraySeq.empty), glsl, sunlit)).environment, EnvironmentAsker.radiance))
      val without = clear.askFrom(ArraySeq(display), ways(display, 0)).head.map(_.y)
      assert(meanDifference(seen.map(_._1).zip(without)) > 0.2 * mean(seen.map(_._2)))
    }
  }

  deviceTest("smoke with billows, which the cells have not, is as thick and bright from a glass on the whole") {
    val errors = for ((name, kind) <- ArraySeq("tyre" -> SmokeKind.tyre, "tyreBillows" -> SmokeKind.tyreBillows); metres <- ArraySeq(12.0, 200.0)) yield {
      val clouds = ArraySeq.range(0, 6).map(seed => withScope { scope =>
        val smoke = cloud(scope, kind, seed)
        (left = leftOf(smoke, metres), light = givenOf(smoke, metres))
      })
      val left = clouds.flatMap(_.left)
      val light = clouds.flatMap(_.light)
      val thicker = mean(left.map((march, map) => map - march))
      val brighter = mean(light.map(_._1)) / mean(light.map(_._2)) - 1
      info(f"$name $metres%.0f m: of ${mean(left.map(_._2))}%.3f it lets $thicker%.3f less through, gives $brighter%.3f more light; a way is off by ${meanDifference(left)}%.3f and ${meanDifference(light) / mean(light.map(_._2))}%.3f")
      (thicker, brighter)
    }
    for ((thicker, brighter) <- errors) assert(Math.abs(thicker) < 0.04 && Math.abs(brighter) < 0.1, "one factor stands for the gaps of billows")
  }

  deviceTest("a ball is as deep backwards, and from beside the eye ahead, as the integral of its density says") {
    withScope { scope =>
      val balls = ArraySeq(-6, 6).map(z => TestPuffs.puff(eye + Pga3dVector(0, 0, z), radius = 1.5, amount = 6))
      val smoke = scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, balls), glsl))
      val ahead = TestSmoke.way(display, 0.02, 0.01, 40)
      val ways = ArraySeq(ahead, ahead.copy(direction = ahead.direction * -1.0), ahead.copy(place = ahead.place + Pga3dVector(0.7, 0, 0)))
      val left = smoke.left(display, ways).map(_.y)
      info(left.map(one => f"$one%.3f").mkString(" "))
      for ((found, aside) <- left.zip(ArraySeq(0.1, 0.1, 0.6))) {
        val exact = Math.exp(-6 / (Puff.volume * 1.5 * 1.5) * 16 / 15 * Math.pow(1 - aside * aside / (1.5 * 1.5), 2.5))
        assert(Math.abs(found - exact) < 0.05, exact)
      }
    }
  }

  deviceTest("smoke that a way does not meet changes nothing of what is seen along it") {
    withScope { scope =>
      val puffs = ArraySeq(TestPuffs.puff(glass + Pga3dVector(0, 0, 3), radius = 2, amount = 30), TestPuffs.puff(glass + Pga3dVector(0, 0, -40), radius = 2, amount = 30))
      val smoke = scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, puffs), glsl, sunlit))
      for (left <- smoke.left(display, ways(display, 20))) assert(Math.abs(left.y - 1) < 1e-3)
      for (light <- smoke.given_(display, ways(display, 20))) assert(light.norm < 1)
    }
  }
}
