package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class SmokeLampsSuite extends VulkanGlslSuite {
  private val eye = Pga3dPoint(203.3, 1.4, -541.9)
  private val display = TestSmoke.display(eye)
  private val center = eye + Pga3dVector(0, 0, 7)
  private val radius = 3.3
  private val night = TestSmoke.black

  private def motion(amount: Double): SmokeMotion = TestPuffs.motion(TestPuffs.smooth, ArraySeq(TestPuffs.puff(center, radius, amount)))

  private def ways(count: Int = 21, up: Double = 0): ArraySeq[SkyQuestion] =
    ArraySeq.tabulate(count)(i => TestSmoke.way(display, 0.4 * (2.0 * i / (count - 1) - 1), up, 60))

  private def lobe(cosine: Double): Double = (1 - 0.62 * 0.62) / (4 * Math.PI * Math.pow(1 + 0.62 * 0.62 - 1.24 * cosine, 1.5))

  /** of light scattered once in the ball of [[motion]] */
  private def exact(amount: Double, lamps: ArraySeq[TestLamp], way: Pga3dVector): Double = {
    def density(at: Pga3dPoint): Double = {
      val inside = 1 - (at - center).normSquare / (radius * radius)
      if (inside <= 0) 0 else amount / (Puff.volume * radius * radius * radius) * inside * inside
    }
    def depth(from: Pga3dPoint, to: Pga3dPoint): Double = {
      val all = to - from
      (0 until 60).map(i => density(from + all * ((i + 0.5) / 60))).sum * all.norm / 60
    }
    val step = 0.02
    (for (i <- 0 until 700; at = eye + way * (step * (i + 0.5)); here = density(at) if here > 0) yield {
      val lit = for (lamp <- lamps) yield {
        val towards = (lamp.place - at).normalizedByNorm
        lamp.luxAt(at) * Math.exp(-depth(at, lamp.place)) * lobe(way antiDotI towards)
      }
      0.99 * here * step * Math.exp(-depth(eye, at)) * lit.sum
    }).sum
  }

  private def seen(amount: Double, lamps: TestLamps, ways: ArraySeq[SkyQuestion], below: Environment = night, settings: SmokeSettings = SmokeSettings())
                  (using VulkanDevice): ArraySeq[Double] = withScope { scope =>
    scope(new TestSmoke(motion(amount), glsl, below, lamps, settings)).given_(display, ways).map(_.y)
  }

  for ((name, lamps, amount) <- ArraySeq(
    ("a cone from the side", ArraySeq(TestLamp(center + Pga3dVector(-4, 0.2, 0), 1000, axis = Pga3dVector(1, 0, 0), cosine = 0.8)), 2.0),
    ("a lamp behind it", ArraySeq(TestLamp(center + Pga3dVector(0.5, 0, 6), 1000)), 2.0),
    ("a lamp beside the eye", ArraySeq(TestLamp(eye + Pga3dVector(0.7, 0, 0), 1000)), 2.0),
    ("two lamps, one to the left and one to the right", ArraySeq(TestLamp(center + Pga3dVector(-5, 0, 0), 1000), TestLamp(center + Pga3dVector(5, 0, 0), 1000)), 2.0),
    ("a lamp behind it when it is deep", ArraySeq(TestLamp(center + Pga3dVector(0.5, 0, 6), 1000)), 20.0))) {
    deviceTest(s"smoke is lit as an integral of light scattered once says: $name") {
      val asked = ways() ++ ways(up = 0.15)
      val found = seen(amount, new TestLamps(lamps), asked)
      val known = asked.map(way => exact(amount, lamps, way.direction))
      info(found.zip(known).map((a, b) => f"$a%.2f/$b%.2f").mkString(" "))
      info(f"all of it ${found.sum / known.sum}%.3f")
      for ((a, b) <- found.zip(known)) assert(Math.abs(a - b) < 0.2 * b + 0.05 * known.max, s"$a and not $b")
    }
  }

  deviceTest("the glow around a lamp that goes through smoke stays as bright as its integral says") {
    withScope { scope =>
      val asked = for (up <- ArraySeq.range(-8, 9); right <- ArraySeq.range(-8, 9)) yield TestSmoke.way(display, 0.02 * right, 0.02 * up, 60)
      val places = ArraySeq.tabulate(12)(i => Pga3dVector(0.07, 0.07, 0.1 * i - 0.6)) ++ ArraySeq.tabulate(7)(i => Pga3dVector(0.07 + 0.14 * (i - 3), 0.07, 0))
      val shares = for (place <- places) yield {
        val lamps = ArraySeq(TestLamp(center + place, 1000))
        seen(2, new TestLamps(lamps), asked).sum / asked.map(way => exact(2, lamps, way.direction)).sum
      }
      info(shares.map(share => f"$share%.2f").mkString(" "))
      assert(shares.max / shares.min < 1.25 && Math.abs(shares.sum / shares.size - 1) < 0.15)
    }
  }

  deviceTest("what hides the sun darkens the smoke behind it, by day; the shadow of the smoke on the ground is that of the smoke alone") {
    withScope { scope =>
      val sunlit = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0.1, 1, 0).normalizedByNorm, Illuminance(50_000, 50_000, 50_000)))
      val asked = ways(up = 0.1)
      val shaded = seen(20, new TestLamps(ArraySeq.empty, shadeFrom = center.x), asked, sunlit)
      val clear = seen(20, new TestLamps(ArraySeq.empty), asked, sunlit)
      info(shaded.zip(clear).map((a, b) => f"${a / b}%.2f").mkString(" "))
      // x grows to the left
      assert(shaded.zip(clear).take(8).forall((a, b) => a < 0.05 * b) && shaded.zip(clear).takeRight(8).forall((a, b) => a > 0.95 * b))

      val ground = ArraySeq.tabulate(20)(i => Pga3dPoint(center.x + 0.3 * (i - 10), 0, center.z))
      val shadows = for (shadeFrom <- ArraySeq(center.x, 1e9)) yield
        scope(new SmokeProbe(motion(6), glsl, "vec4(sunThrough(push.sky, from.place))", sunlit, new TestLamps(ArraySeq.empty, shadeFrom))).ask(display, ground).map(_.x)
      assert(shadows(0) == shadows(1) && shadows(0).min < 0.8)
    }
  }

  deviceTest("smoke made for lamps is the same without any as smoke made without them, and so with lamps when the setting leaves them out") {
    val sunlit = new PlainEnvironment(Radiance(4000, 5000, 7000), Radiance(2000, 2000, 1800), DirectionalLight(Pga3dVector(0.5, 0.6, 0.4).normalizedByNorm, Illuminance(80_000, 76_000, 70_000)))
    withScope { scope =>
      def given_(lamps: TestLamps | Null, settings: SmokeSettings = SmokeSettings()): ArraySeq[Pga3dVector] =
        scope(new TestSmoke(motion(6), glsl, sunlit, lamps, settings)).given_(display, ways())
      val one = new TestLamps(ArraySeq(TestLamp(center + Pga3dVector(0, 1, 4), 1e6)))
      val without = given_(null)
      val none = given_(new TestLamps(ArraySeq.empty))
      assert(none.zip(without).forall((a, b) => (a - b).norm < 0.02 * b.norm))
      assert(given_(one, SmokeSettings(lamps = false)) == without)
      assert(given_(one).zip(without).exists((a, b) => a.y > 1.5 * b.y))
    }
  }

  deviceTest("a lamp of millions of candela in smoke is bright and leaves no broken number") {
    val found = seen(6, new TestLamps(ArraySeq(TestLamp(center, 3e7))), ways())
    assert(found.forall(nits => nits.isFinite && nits > 0) && found.max > 1e4)
  }

  deviceTest("smoke for lamps is refused where nobody has drawn it, and where it is of another list") {
    withScope { scope =>
      val environment = scope(new SmokeEnvironment(motion(2), night, TestLamps.glsl, glsl))
      val lamps = new TestLamps(ArraySeq(TestLamp(center, 1000)))
      def write(list: VulkanCommandList): Unit = environment.write(list, display)
      def draw(list: VulkanCommandList): Unit = environment.draw(list, lamps.write(list, display.origin))

      device.queue.run("test/drawn") { list =>
        write(list)
        draw(list)
        draw(list)
      }
      device.queue.run("test/not drawn")(write)
      assert(intercept[IllegalStateException](device.queue.run("test/next")(write)).getMessage.nn.contains("was not drawn"))
      device.queue.run("test/first")(write)
      assert(intercept[IllegalStateException](device.queue.run("test/another")(draw)).getMessage.nn.contains("another list"))
      intercept[IllegalStateException](device.queue.run("test/told once")(write))

      class Failed extends RuntimeException
      intercept[Failed](device.queue.run("test/given up") { list =>
        write(list)
        throw new Failed
      })
      device.queue.run("test/after it") { list =>
        write(list)
        draw(list)
      }

      val alone = scope(new SmokeEnvironment(motion(2), night, lamps = null, glsl))
      device.queue.run("test/alone") { list =>
        alone.write(list, display)
        assert(intercept[IllegalStateException](alone.draw(list, lamps.write(list, display.origin))).getMessage.nn.contains("without the functions of lamps"))
      }
    }
  }
}
