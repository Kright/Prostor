package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class SmokeLightSuite extends VulkanGlslSuite {
  private val eye = Pga3dPoint(203.3, 1.4, -541.9)
  private val display = TestSmoke.display(eye)
  private val lux = 50_000.0

  private def sunlit(towards: Pga3dVector, sky: Double = 0, ground: Double = 0): PlainEnvironment = {
    new PlainEnvironment(Radiance(sky, sky, sky), Radiance(ground, ground, ground), DirectionalLight(towards.normalizedByNorm, Illuminance(lux, lux, lux)))
  }

  /** an even ball: puffs strewn over it
   *
   * @param deep the depth through its middle */
  private def ball(center: Pga3dPoint, radius: Double, deep: Double): ArraySeq[Puff] = {
    val random = new Random(6)
    val count = 1500
    val density = deep / (2 * radius)
    val amount = density * 4.0 / 3 * Math.PI * radius * radius * radius / count
    ArraySeq.fill(count) {
      val way = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm
      TestPuffs.puff(center + way * (radius * Math.cbrt(random.nextDouble())), radius = 0.18 * radius, amount, random)
    }
  }

  /** the mean over the disc of a ball in the middle of the display */
  private def acrossBall(metres: Double, radius: Double): ArraySeq[SkyQuestion] = {
    val edge = radius / metres
    val ways = for (x <- -10 to 10; y <- -10 to 10 if x * x + y * y <= 100) yield TestSmoke.way(display, edge * x / 10, edge * y / 10, 60)
    ways.to(ArraySeq)
  }

  deviceTest("a ball is as bright from each side as a Monte Carlo of light scattered in it says") {
    // what goes to the eye for a lux of the sun, a steradian; the rows are by the depth, the columns by the cosine between the ways of the light before and after
    val cosines = ArraySeq(-0.95, -0.55, -0.05, 0.45, 0.75, 0.95)
    val known = ArraySeq(
      1.0 -> ArraySeq(0.008, 0.011, 0.017, 0.036, 0.075, 0.211),
      2.0 -> ArraySeq(0.017, 0.021, 0.032, 0.057, 0.105, 0.256),
      5.0 -> ArraySeq(0.040, 0.046, 0.057, 0.081, 0.111, 0.186),
      15.0 -> ArraySeq(0.089, 0.082, 0.076, 0.070, 0.067, 0.061))
    withScope { scope =>
      val metres = 14.0
      val radius = 3.0
      val ways = acrossBall(metres, radius)
      val errors = for ((deep, row) <- known) yield {
        val motion = TestPuffs.motion(TestPuffs.smooth, ball(eye + Pga3dVector(0, 0, metres), radius, deep))
        motion.air.ground = SmokeGround.level(-50)
        val seen = for (cosine <- cosines) yield {
          // the eye looks along z; the sun is as high as the eye, so the ground gets nothing of it
          val below = sunlit(Pga3dVector(Math.sqrt(1 - cosine * cosine), 0, cosine))
          val given_ = scope(new TestSmoke(motion, glsl, below)).given_(display, ways)
          given_.map(_.y).sum / ways.size / lux
        }
        info(s"$deep deep: ${seen.map(nits => f"$nits%.3f").mkString(" ")}, known ${row.mkString(" ")}")
        seen.zip(row).map((a, b) => Math.log(a / b))
      }
      val all = errors.flatten
      val rms = Math.sqrt(all.map(error => error * error).sum / all.size)
      info(s"rms $rms, the worst ${Math.exp(all.map(Math.abs).max)} times")
      assert(rms < 0.3 && all.map(Math.abs).max < Math.log(2))
    }
  }

  deviceTest("a thick cloud in the sun is white, and never brighter than white paper on the ground") {
    withScope { scope =>
      val below = sunlit(Pga3dVector(0.2, 1, -0.8), sky = 5000, ground = 3000)
      val motion = TestPuffs.motion(TestPuffs.smooth, ball(eye + Pga3dVector(0, 1.5, 14), radius = 3, deep = 40))
      val nits = scope(new TestSmoke(motion, glsl, below)).given_(display, acrossBall(14, 1.5))
      val paper = (lux + Math.PI * 4000) / Math.PI
      val mean = nits.map(_.y).sum / nits.size
      info(s"the cloud is ${mean / paper} of the paper, ${nits.map(_.y).max / paper} at most")
      assert(nits.forall(_.y < paper) && mean > 0.15 * paper)
      val hue = nits.map(c => (c.z - c.x) / c.y)
      info(s"blue is brighter than red by ${hue.sum / hue.size} of the green, by ${hue.map(Math.abs).max} at most")
      assert(Math.abs(hue.sum / hue.size) < 0.08 && hue.map(Math.abs).max < 0.3)
    }
  }

  deviceTest("smoke in front of a dark wall is blue, and a white wall behind it is cream") {
    withScope { scope =>
      val motion = TestPuffs.motion(TestPuffs.smooth, ball(eye + Pga3dVector(0, 0, 14), radius = 3, deep = 0.5))
      val smoke = scope(new TestSmoke(motion, glsl, sunlit(Pga3dVector(0, 1, 0), sky = 5000, ground = 1000)))
      val ways = acrossBall(14, 1)
      assert(smoke.given_(display, ways).forall(nits => nits.z > 1.2 * nits.x))
      assert(smoke.left(display, ways).forall(left => left.x > 1.1 * left.z))
    }
  }

  deviceTest("smoke casts its shadow on the ground, as deep as it is towards the sun, unless the setting says it does not") {
    withScope { scope =>
      val towards = Pga3dVector(0.5, 1, 0.2).normalizedByNorm
      val center = eye + Pga3dVector(2, 0.6, 7)
      val puff = TestPuffs.puff(center, radius = 1.5, amount = 6)
      val probe = scope(new SmokeProbe(TestPuffs.motion(SmokeKind.tyre, ArraySeq(puff)), glsl, "vec4(sunThrough(push.sky, from.place))", sunlit(towards)))
      val foot = center - towards * (center.y / towards.y)
      val places = ArraySeq.tabulate(25)(i => foot + Pga3dVector(0.25 * (i - 12), 0, 0))
      val through = probe.ask(display, places).map(_.x)
      val errors = for ((found, place) <- through.zip(places)) yield {
        val to = center - place
        val aside2 = (to.normSquare - Math.pow(to antiDotI towards, 2)) / 2.25
        val exact = if (aside2 < 1) Math.exp(-6 / (Puff.volume * 2.25) * 16 / 15 * Math.pow(1 - aside2, 2.5)) else 1.0
        Math.abs(found - exact)
      }
      info(s"the darkest is ${through.min}, wrong by ${errors.max} at most, by ${errors.sum / errors.size} in the mean")
      assert(errors.max < 0.12 && errors.sum / errors.size < 0.04)
      probe.environment.settings = SmokeSettings(castsShadow = false)
      assert(probe.ask(display, places).forall(_.x == 1))
    }
  }

  deviceTest("an eye inside smoke sees the same light up to the edges of its display, whatever the size of the map") {
    withScope { scope =>
      // a veil in the sun on the left; on the right it is in the shadow of a thick cloud
      val veil = for (x <- -8 to 8 by 2; y <- -2 to 4 by 2; z <- 0 to 8 by 2) yield TestPuffs.puff(eye + Pga3dVector(x, y, z), radius = 2.2, amount = 0.8)
      val thick = for (y <- -2 to 4 by 2; z <- 0 to 8 by 2) yield TestPuffs.puff(eye + Pga3dVector(-0.5, y, z + 3), radius = 1.6, amount = 30)
      val environment = scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, veil ++ thick), glsl, sunlit(Pga3dVector(1, 0.05, 0))))
      val ways = for (i <- ArraySeq.range(-20, 21); (right, up) <- ArraySeq((-0.86, 0.026 * i), (0.86, 0.026 * i), (0.042 * i, 0.53), (0.042 * i, -0.53))) yield TestSmoke.way(display, right, up, 100)
      val seen = for (i <- ArraySeq.range(0, 12)) yield {
        environment.environment.settings = SmokeSettings(texel = 0.006 + 0.0002 * i)
        environment.given_(display, ways).map(_.y)
      }
      val errors = for (i <- ways.indices) yield {
        val sorted = seen.map(_(i)).sorted
        Math.max(sorted.last / sorted(6), sorted(6) / sorted.head) - 1
      }
      info(s"${errors.max} at most, ${errors.sum / errors.size} in the mean")
      assert(errors.max < 0.1)
    }
  }

  deviceTest("the light of a cloud does not jump when the eye goes on and the grid after it") {
    withScope { scope =>
      val random = new Random(5)
      val puffs = TestPuffs.strewn(random, 80, eye + Pga3dVector(0, 0, 9), wide = 4).map(puff => puff.copy(radius = puff.radius + 0.25, amount = 1.5))
      val smoke = scope(new TestSmoke(TestPuffs.motion(SmokeKind.tyre, puffs), glsl, sunlit(Pga3dVector(0.5, 0.6, 0.4), sky = 5000, ground = 1000)))
      val frames = ArraySeq.tabulate(120) { frame =>
        val display = TestSmoke.display(eye + Pga3dVector(0.004 * frame, 0, 0.02 * frame))
        smoke.given_(display, ArraySeq.tabulate(64)(i => TestSmoke.way(display, 0.06 * (i % 8) - 0.2, 0.04 * (i / 8) - 0.15, 60))).map(_.y)
      }
      val mean = frames.flatten.sum / frames.flatten.size
      val jumps = frames.lazyZip(frames.drop(1)).lazyZip(frames.drop(2)).map((a, b, c) => a.indices.map(i => Math.abs(a(i) - 2 * b(i) + c(i)) / mean).max)
      info(s"the largest second difference is ${jumps.max} of the mean, the mean of the largest ${jumps.sum / jumps.size}")
      assert(jumps.max < 0.1)
    }
  }
}
