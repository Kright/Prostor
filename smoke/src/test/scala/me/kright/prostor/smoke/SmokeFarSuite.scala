package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class SmokeFarSuite extends VulkanGlslSuite {
  private val far = SmokeSettings(farthest = 1500)
  private val eye = Pga3dPoint(203.3, 401.4, -541.9)
  private val display = TestSmoke.display(eye)

  private def day: PlainEnvironment = {
    new PlainEnvironment(Radiance(3000, 3000, 3000), Radiance(1000, 1000, 1000), DirectionalLight(Pga3dVector(0.3, 0.6, -0.5).normalizedByNorm, Illuminance(80_000, 80_000, 80_000)))
  }

  /** ways from an eye that looks along z at a trail across it, by columns 1 m from each other */
  private def across(viewpoint: Viewpoint, spot: Pga3dPoint, columns: Int, rows: Int, high: Double): ArraySeq[SkyQuestion] = {
    val ways = for (x <- 0 until columns; y <- 0 until rows) yield {
      val to = spot + Pga3dVector(x - columns / 2, ((y + 0.5) / rows - 0.5) * high, 0) - viewpoint.position
      SkyQuestion(to.normalizedByNorm, place = viewpoint.position - viewpoint.origin, metres = 3000)
    }
    ways.to(ArraySeq)
  }

  deviceTest("a thin trail gives as much light from 100 m as from 1.1 km, and does not flicker as the eye goes on") {
    withScope { scope =>
      val smoke = scope(new TestSmoke(TestTrail.motion(), glsl, day, settings = far))
      for (behind <- ArraySeq(300.0, 700.0)) {
        val spot = TestTrail.behind(behind)
        val seen = for (metres <- ArraySeq(100.0, 300.0, 600.0, 1100.0)) yield {
          val high = Math.max(20.0, 12 * far.texel * metres)
          val steps = for (step <- 0 until 10) yield {
            val place = spot + Pga3dVector(0, 0.1 * step * far.texel * metres, -metres)
            val viewpoint = TestSmoke.display(place)
            val nits = smoke.given_(viewpoint, across(viewpoint, spot, columns = 40, rows = 60, high)).map(_.y)
            (light = nits.sum * high / 60 / 40, middle = nits.grouped(60).map(_.max).sum / 40)
          }
          val middle = steps.map(_.middle)
          val flicker = middle.max / middle.min - 1
          info(s"$behind m behind, from $metres m: light ${steps.map(_.light).sum / 10}, the middle changes by $flicker")
          assert(flicker < 0.18, metres)
          steps.map(_.light).sum / 10
        }
        assert(seen.max / seen.min < 1.2, seen)
      }
    }
  }

  deviceTest("a thick trail is as bright far away as near, the sun on any side of it") {
    withScope { scope =>
      val spot = Pga3dPoint(0, 600, 0)
      val suns = ArraySeq("behind the eye" -> Pga3dVector(0.2, 0.35, -1), "aside" -> Pga3dVector(1, 0.35, 0.3), "ahead" -> Pga3dVector(0.2, 0.35, 1))
      for (depth <- ArraySeq(2.0, 7.0); (name, toSun) <- suns) {
        val random = new Random(5)
        val puffs = ArraySeq.tabulate(400) { i =>
          TestPuffs.puff(spot + Pga3dVector(0.5 * (i - 200), 0.5 * random.nextGaussian(), 0.5 * random.nextGaussian()), radius = 3, amount = 1.5 * depth, random)
        }
        val below = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(toSun.normalizedByNorm, Illuminance(80_000, 80_000, 80_000)))
        val smoke = scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, puffs), glsl, below, settings = far))
        val seen = for (metres <- ArraySeq(15.0, 100.0, 300.0, 600.0, 1100.0)) yield {
          val viewpoint = TestSmoke.display(spot + Pga3dVector(0, 0, -metres))
          val ways = across(viewpoint, spot, columns = 20, rows = 60, high = Math.max(8.0, 12 * far.texel * metres))
          smoke.given_(viewpoint, ways).map(_.y).sum / smoke.left(viewpoint, ways).map(1 - _.y).sum
        }
        info(f"$depth%.0f deep, the sun $name: ${seen.map(nits => f"$nits%.0f").mkString(", ")} cd/m²")
        assert(seen.max / seen.min < 1.35, seen)
        assert(seen.tail.max / seen.tail.min < 1.1, seen)
      }
    }
  }

  deviceTest("smoke fades over the last fifth of the distance, with no edge, whatever it is") {
    withScope { scope =>
      for (farthest <- ArraySeq(280.0, 1500.0)) {
        val left = ArraySeq.tabulate(41) { i =>
          val puff = TestPuffs.puff(eye + Pga3dVector(0, 0, farthest * (0.7 + 0.01 * i)), radius = 0.1 * farthest, amount = 0.02 * farthest * farthest)
          val smoke = new TestSmoke(TestPuffs.motion(TestPuffs.smooth, ArraySeq(puff)), glsl, settings = SmokeSettings(farthest = farthest))
          try -Math.log(smoke.left(display, ArraySeq(TestSmoke.way(display, 0, 0, 3000))).head.y) finally smoke.close()
        }
        val steps = left.zip(left.drop(1)).map(_ - _)
        assert(left(9) > 0.9 * left(0) && left.drop(30).forall(_ == 0), left)
        assert(steps.min > -0.02 * left(0) && steps.max < 0.12 * left(0), steps)
      }
    }
  }

  deviceTest("near smoke is the same however far it is drawn") {
    withScope { scope =>
      val motion = TestPuffs.motion(SmokeKind.tyre, TestPuffs.strewn(new Random(3), 100, eye + Pga3dVector(0, 0, 12), wide = 5))
      val ways = ArraySeq.tabulate(400)(i => TestSmoke.way(display, 0.04 * (i % 20) - 0.4, 0.02 * (i / 20) - 0.2, if (i % 3 == 0) 12 else 60))
      val seen = for (settings <- ArraySeq(SmokeSettings(), far)) yield {
        val smoke = scope(new TestSmoke(motion, glsl, day, settings = settings))
        (left = smoke.left(display, ways), given_ = smoke.given_(display, ways))
      }
      assert(seen(0).left.zip(seen(1).left).map((a, b) => (a - b).norm).max < 0.004)
      assert(seen(0).given_.zip(seen(1).given_).map((a, b) => (a - b).norm).max < 0.004 * seen(0).given_.map(_.norm).max)
    }
  }

  deviceTest("the air before far smoke dims it and gives its own light, and the shadow of a cloud is on it; by default not") {
    withScope { scope =>
      def nits(settings: SmokeSettings, metres: Double, below: Environment): Double = {
        val puff = TestPuffs.puff(eye + Pga3dVector(0, 0, metres), radius = 0.1 * metres, amount = 0.2 * metres * metres)
        val smoke = scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, ArraySeq(puff)), glsl, below, settings = settings))
        smoke.given_(display, ArraySeq(TestSmoke.way(display, 0, 0, 1400))).head.y
      }

      val clear = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector.y, Illuminance(80_000, 80_000, 80_000)))
      val alone = nits(far, 1000, clear)
      val hazy = nits(far, 1000, new TestHaze(sunlit = 1))
      val shaded = nits(far, 1000, new TestHaze(sunlit = 0))
      info(s"$alone cd/m² in clear air, $hazy in haze, $shaded in the shadow")
      val share = Math.exp(-0.92)
      assert(Math.abs((hazy - shaded) / (alone * share) - 1) < 0.05)
      assert(Math.abs(shaded / (1000 * (1 - share)) - 1) < 0.05)

      assert(nits(SmokeSettings(), 100, new TestHaze(sunlit = 0)) == nits(SmokeSettings(), 100, new TestHaze(sunlit = 1)))
    }
  }
}
