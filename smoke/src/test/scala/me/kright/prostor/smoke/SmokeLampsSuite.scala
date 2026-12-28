package me.kright.prostor.smoke

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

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

  /** a layer of smoke over the ground, 23 m wide, and a beam along it */
  private val layer = {
    val random = new Random(3)
    for (i <- -14 to 14; k <- -14 to 14) yield
      TestPuffs.puff(Pga3dPoint(203.3 + 0.8 * i + random.between(-0.2, 0.2), random.between(0.6, 0.8), -541.9 + 0.8 * k + random.between(-0.2, 0.2)), radius = 1, amount = 0.5, random)
  }
  private val aimed = Pga3dPoint(203.3, 0.7, -541.9)
  private val beam = TestLamp(aimed + Pga3dVector(-9, 0, -7), 1000, axis = Pga3dVector(0.8, 0, 0.6), cosine = 0.9)

  /** straight down on [[layer]], as wide from each height */
  private def above(metres: Double): Viewpoint = {
    val eye = aimed + Pga3dVector(0.3, metres, 0.2)
    val camera = Camera(eye, forward = -Pga3dVector.y, up = Pga3dVector(0.1, 0, 1), Pga3dViewWindow.symmetric(2 * Math.atan(6 / metres), aspect = 1.5))
    Viewpoint(eye, ArraySeq(ViewGroup(camera, x = 0, y = 0, width = 1200, height = 800)))
  }

  private def waysOf(viewpoint: Viewpoint, wide: Int, high: Int): ArraySeq[SkyQuestion] =
    for (y <- ArraySeq.range(0, high); x <- ArraySeq.range(0, wide)) yield
      SkyQuestion(viewpoint.groups(0).cameras(0).towards((x + 0.5) / wide, (y + 0.5) / high).normalizedByNorm, place = viewpoint.position - viewpoint.origin, metres = 100)

  /** the light of the smoke on a way that is in the beam, all of it by a lamp without edges being 1 */
  private def shareInBeam(from: Pga3dPoint, way: Pga3dVector): Double = {
    def density(at: Pga3dPoint): Double = layer.iterator.map { puff =>
      val inside = 1 - (at - puff.center).normSquare / (puff.radius * puff.radius)
      if (inside <= 0) 0 else puff.amount / (Puff.volume * Math.pow(puff.radius, 3)) * inside * inside
    }.sum

    val (nearest, step) = ((from.y - 1.8) / -way.y, 0.075 / -way.y)
    var through = 1.0
    var lit, all = 0.0
    for (i <- 0 until 24) {
      val at = from + way * (nearest + step * (i + 0.5))
      val depth = density(at) * step
      lit += through * depth * beam.luxAt(at)
      all += through * depth * beam.copy(cosine = -2).luxAt(at)
      through *= Math.exp(-depth)
    }
    lit / all
  }

  for ((name, settings, bounds) <- ArraySeq(("", SmokeSettings(), ArraySeq(10.0 -> 0.015, 25.0 -> 0.02, 50.0 -> 0.04)), (", by the settings of a weak card", SmokeSettings.light, ArraySeq(10.0 -> 0.02, 25.0 -> 0.05, 50.0 -> 0.08)));
       (metres, most) <- bounds) {
    deviceTest(s"from $metres m above the edge of a beam in smoke is that of the beam, without squares$name") {
      val viewpoint = above(metres)
      val asked = waysOf(viewpoint, wide = 60, high = 40)
      val ArraySeq(part, all) = for (lamp <- ArraySeq(beam, beam.copy(cosine = -2))) yield
        withScope(scope => scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, layer), glsl, night, new TestLamps(ArraySeq(lamp)), settings)).given_(viewpoint, asked).map(_.y))
      val wrong = asked.indices.map(i => part(i) / all(i) - shareInBeam(viewpoint.position, asked(i).direction))
      val rms = Math.sqrt(wrong.map(share => share * share).sum / wrong.size)
      info(f"rms $rms%.3f, ${wrong.map(_.abs).max}%.3f at most")
      assert(rms < most)
    }
  }

  /** of [[layer]], cd/m² */
  private def meanFrom(smoke: TestSmoke, metres: Double): Double = {
    val asked = waysOf(above(metres), wide = 24, high = 16)
    smoke.given_(above(metres), asked).map(_.y).sum / asked.size
  }

  /** the largest second difference of the light while the eye goes up, by its mean */
  private def jumpBetween(smoke: TestSmoke, low: Double, high: Double): Double = {
    val onTheWay = ArraySeq.tabulate(100)(i => meanFrom(smoke, low + (high - low) * i / 99))
    (1 until onTheWay.size - 1).map(i => Math.abs(onTheWay(i + 1) - 2 * onTheWay(i) + onTheWay(i - 1))).max / (onTheWay.sum / onTheWay.size)
  }

  deviceTest("smoke in the sun is as bright from high above as from near by, and does not jump as the eye goes up") {
    val sunlit = new PlainEnvironment(Radiance(4000, 5000, 7000), Radiance(2000, 2000, 1800), DirectionalLight(Pga3dVector(0.5, 0.6, 0.4).normalizedByNorm, Illuminance(80_000, 76_000, 70_000)))
    withScope { scope =>
      val smoke = scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, layer), glsl, sunlit, new TestLamps(ArraySeq.empty)))
      val (near, far) = (meanFrom(smoke, 14), meanFrom(smoke, 50))
      info(f"$near%.0f cd/m² from 14 m, $far%.0f from 50 m")
      assert(Math.abs(far / near - 1) < 0.2)
      val jump = jumpBetween(smoke, 4, 14)
      info(f"the largest second difference is $jump%.4f")
      assert(jump < 0.01)
    }
  }

  deviceTest("nothing jumps where the finest cells give way to the next ones, by the settings of a weak card from 10 to 18 m above") {
    withScope { scope =>
      val smoke = scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, layer), glsl, night, new TestLamps(ArraySeq(beam)), SmokeSettings.light))
      val jump = jumpBetween(smoke, 10, 18)
      info(f"the largest second difference is $jump%.4f, ${meanFrom(smoke, 10)}%.3f cd/m² from 10 m and ${meanFrom(smoke, 18)}%.3f from 18")
      assert(jump < 0.01)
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
