package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class SmokeColumnsSuite extends VulkanGlslSuite {
  private val eye = Pga3dPoint(203.3, 1.4, -541.9)
  private val display = TestSmoke.display(eye)

  /** the depth of even puffs along a way, by the sum of 4000 pieces */
  private def depth(puffs: Iterable[Puff], way: SkyQuestion): Double = {
    val step = way.metres / 4000.0
    val points = (0 until 4000).map(i => eye + way.direction * ((i + 0.5) * step))
    puffs.map { puff =>
      val inside = points.map(point => Math.max(1 - (point - puff.center).normSquare / (puff.radius * puff.radius), 0))
      inside.map(share => share * share).sum * step * puff.amount / (Puff.volume * puff.radius * puff.radius * puff.radius)
    }.sum
  }

  private def requireExact(puffs: ArraySeq[Puff], ways: ArraySeq[SkyQuestion], slices: Int, error: Double)(using VulkanDevice): Unit = withScope { scope =>
    val smoke = scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, puffs), glsl))
    smoke.environment.settings = SmokeSettings(slices = slices)
    val left = smoke.left(display, ways)
    for ((found, way) <- left.zip(ways)) {
      val exact = depth(puffs, way)
      assert(Math.abs(found.y - Math.exp(-exact)) < error, way)
      assert(Math.abs(found.x - Math.exp(-0.8 * exact)) < error && Math.abs(found.z - Math.exp(-1.3 * exact)) < error, way)
    }
  }

  deviceTest("before a puff, inside it and behind it is what the integral of its density lets through") {
    val puff = TestPuffs.puff(eye + Pga3dVector(0.4, 0.2, 7), radius = 1.5, amount = 6)
    val ways = for (right <- ArraySeq(-0.3, -0.12, -0.05, 0.0, 0.1); up <- ArraySeq(-0.1, 0.0, 0.03, 0.15); metres <- ArraySeq(2.0, 5.0, 6.0, 6.7, 7.2, 8.0, 9.0, 40.0))
      yield TestSmoke.way(display, right, up, metres)
    for ((slices, error) <- ArraySeq((32, 0.22), (48, 0.15))) requireExact(ArraySeq(puff), ways, slices, error)
    // over the whole way the slices do not matter
    requireExact(ArraySeq(puff), ways.filter(_.metres > 30), slices = 16, error = 0.006)
  }

  deviceTest("what is seen through smoke is of its hue, from the eye and from elsewhere, and green does not go by it") {
    withScope { scope =>
      val puff = TestPuffs.puff(eye + Pga3dVector(0, 0, 10), radius = 3, amount = 20)
      val seen = TestSmoke.way(display, 0, 0, 40)
      val ways = ArraySeq(seen, seen.copy(place = seen.place + Pga3dVector(0.5, 0, 0)))
      val green = for (hue <- ArraySeq(SmokeHue.fine, SmokeHue.grey, SmokeHue(red = 2, blue = 0.5))) yield {
        val smoke = scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, ArraySeq(puff)), glsl, settings = SmokeSettings(hue = hue)))
        val left = smoke.left(display, ways)
        for (share <- left) {
          assert(share.y > 0.05 && share.y < 0.8, share)
          assert(Math.abs(share.x - Math.pow(share.y, hue.red)) < 0.003 && Math.abs(share.z - Math.pow(share.y, hue.blue)) < 0.003, share)
        }
        left.map(_.y)
      }
      assert(green.distinct.size == 1, green)
    }
  }

  deviceTest("the same for many puffs, for one around the eye and for one farther than the last slice begins") {
    val random = new Random(3)
    val strewn = TestPuffs.strewn(random, 60, eye + Pga3dVector(0, 0, 9), wide = 5).map(_.copy(amount = 0.4)).to(ArraySeq)
    val around = TestPuffs.puff(eye + Pga3dVector(0.2, 0.1, 0.3), radius = 1.2, amount = 1)
    val far = TestPuffs.puff(eye + Pga3dVector(0, 0, 200), radius = 8, amount = 100)
    val ways = ArraySeq.fill(200)(TestSmoke.way(display, random.between(-0.6, 0.6), random.between(-0.3, 0.3), Math.exp(random.between(0.0, 5.6))))
    requireExact(strewn :+ around :+ far, ways, slices = 48, error = 0.05)
    // old smoke, from one of its sides to the other
    requireExact(ArraySeq(TestPuffs.puff(eye + Pga3dVector(0, 0, 3.8), radius = 4, amount = 40)), ways, slices = 48, error = 0.05)
  }

  deviceTest("a plane pushed through a puff has no step") {
    withScope { scope =>
      val puff = TestPuffs.puff(eye + Pga3dVector(0, 0, 6), radius = 1.5, amount = 8)
      val smoke = scope(new TestSmoke(TestPuffs.motion(SmokeKind.tyre, ArraySeq(puff)), glsl))
      val left = smoke.left(display, ArraySeq.tabulate(400)(i => TestSmoke.way(display, 0.03, 0.02, 4 + 0.01 * i))).map(_.y)
      val steps = left.zip(left.drop(1)).map((a, b) => a - b)
      assert(left.head > 0.99 && left.last < 0.85)
      assert(steps.min > -1e-3 && steps.max < 3 * (left.head - left.last) / 300)
    }
  }

  deviceTest("puffs at the same distance are the same smoke in any order") {
    withScope { scope =>
      val puffs = ArraySeq.tabulate(12)(i => TestPuffs.puff(eye + Pga3dVector(0.6 * Math.cos(i), 0.6 * Math.sin(i), 8), radius = 1, amount = 1, new Random(i)))
      val ways = ArraySeq.tabulate(100)(i => TestSmoke.way(display, 0.02 * (i % 10) - 0.1, 0.02 * (i / 10) - 0.1, if (i % 3 == 0) 8 else 50))
      def left(order: ArraySeq[Puff]): ArraySeq[Pga3dVector] = scope(new TestSmoke(TestPuffs.motion(SmokeKind.tyre, order), glsl)).left(display, ways)

      // sums of 16 bits are rounded: 0.0055 on the Steam Deck
      for ((a, b) <- left(puffs).zip(left(puffs.reverse))) assert((a - b).norm < 0.008)
    }
  }

  deviceTest("thick smoke at one edge of the map does not get into the veil at the other one") {
    withScope { scope =>
      val puffs = ArraySeq.tabulate(9)(i => TestPuffs.puff(eye + Pga3dVector(5.2, 0.8 * i - 3, 6), radius = 1.5, amount = 9))
      val veil = TestPuffs.puff(eye + Pga3dVector(-5.2, 0.3, 6), radius = 1.5, amount = 0.05)
      val smoke = scope(new TestSmoke(TestPuffs.motion(TestPuffs.smooth, puffs :+ veil), glsl))
      val width = new EyeField(display).width
      for (columns <- ArraySeq(400, 414)) {
        smoke.environment.settings = SmokeSettings(texel = width / columns)
        val edge = 0.9999 * Math.tan(width / 2)
        val ways = for (side <- ArraySeq(-edge, edge); metres <- 5 to 12) yield TestSmoke.way(display, side, 0.05, metres)
        val left = smoke.left(display, ways).map(_.y)
        assert(left.drop(8).forall(_ > 0.96) && left(7) < 0.2, s"$columns columns, $left")
      }
    }
  }

  deviceTest("displays side by side see the same smoke at their seam: a map of one of them shows what the map of all does") {
    withScope { scope =>
      val cockpit = TestCameras.cockpit(Pga3dMotor.id, 2560, 1440)
      val middle = cockpit.copy(groups = ArraySeq(cockpit.groups(1)))
      val random = new Random(4)
      val puffs = ArraySeq.fill(40)(TestPuffs.puff(cockpit.position + Pga3dVector(random.between(-8.0, 8.0), random.between(-1.0, 1.0), 10), radius = 1.2, amount = 1.5, random))
      val smoke = scope(new TestSmoke(TestPuffs.motion(SmokeKind.tyre, puffs), glsl))
      val camera = middle.groups(0).cameras(0)
      val ways = ArraySeq.tabulate(200) { i =>
        SkyQuestion(camera.towards(if (i % 2 == 0) 0.001 else 0.999, (i + 0.5) / 200).normalizedByNorm, place = cockpit.position - cockpit.origin, metres = 40)
      }
      val apart = smoke.left(middle, ways).zip(smoke.left(cockpit, ways)).map((a, b) => Math.abs(a.y - b.y))
      info(s"the largest difference is ${apart.max}")
      assert(apart.max < 0.03)
      assert(smoke.left(middle, ways).map(_.y).min < 0.5)
    }
  }

  deviceTest("an eye that goes on sees nothing jump") {
    withScope { scope =>
      val random = new Random(5)
      val puffs = TestPuffs.strewn(random, 80, eye + Pga3dVector(0, 0, 9), wide = 4).map(puff => puff.copy(radius = puff.radius + 0.25, amount = 0.5))
      val smoke = scope(new TestSmoke(TestPuffs.motion(SmokeKind.tyre, puffs), glsl))
      val frames = ArraySeq.tabulate(60) { frame =>
        val display = TestSmoke.display(eye + Pga3dVector(0.004 * frame, 0, 0.02 * frame))
        smoke.left(display, ArraySeq.tabulate(64)(i => TestSmoke.way(display, 0.06 * (i % 8) - 0.2, 0.04 * (i / 8) - 0.15, 60))).map(_.y)
      }
      val jumps = frames.lazyZip(frames.drop(1)).lazyZip(frames.drop(2)).map((a, b, c) => a.indices.map(i => Math.abs(a(i) - 2 * b(i) + c(i))).max)
      info(s"the largest second difference is ${jumps.max}, the mean of the largest ${jumps.sum / jumps.size}")
      // 0.02 with 32 slices, 0.04 with 48: where the edge of a puff comes into a slice the light turns, it does not step
      assert(jumps.max < 0.05)
    }
  }

  deviceTest("the detail changes a puff and turns with it, and as much is let through on the whole") {
    withScope { scope =>
      val puffs = ArraySeq.tabulate(36)(i => TestPuffs.puff(eye + Pga3dVector(1.2 * (i % 6) - 3, 1.2 * (i / 6) - 3, 12), radius = 1, amount = 0.3, new Random(i)))
      val ways = for (x <- -60 to 60; y <- -60 to 60) yield TestSmoke.way(display, 0.005 * x, 0.005 * y, 60)

      def depths(kind: SmokeKind, puffs: ArraySeq[Puff]): ArraySeq[Double] = {
        scope(new TestSmoke(TestPuffs.motion(kind, puffs), glsl)).left(display, ways.to(ArraySeq)).map(left => -Math.log(left.y))
      }
      val even = depths(TestPuffs.smooth, puffs)
      // as coarse as in a tyre's smoke the whole of 36 puffs is off by 7 % either way
      for (billows <- ArraySeq(0.7, SmokeKind.tyre.billows, SmokeKind.tyreBillows.billows)) {
        val whole = depths(SmokeKind.tyre.copy(billows = billows, fineness = 1.5), puffs).sum / even.sum
        info(s"with billows of $billows the whole depth is $whole of that of even puffs")
        assert(Math.abs(whole - 1) < 0.05)
      }
      val billows = depths(SmokeKind.tyreBillows, puffs)
      assert(billows.zip(even).map((a, b) => Math.abs(a - b)).sum / even.sum > 0.3)
      val turned = depths(SmokeKind.tyreBillows, puffs.map(puff => puff.copy(rotor = TestPuffs.puff(puff.center, 1, 1, new Random(puff.hashCode)).rotor)))
      assert(turned.zip(billows).map((a, b) => Math.abs(a - b)).sum / even.sum > 0.3)
    }
  }

  deviceTest("without a puff an environment is what it is without smoke, bit for bit") {
    withScope { scope =>
      val below = new PlainEnvironment(sky = Radiance(100, 200, 300), ground = Radiance(50, 40, 30), sun = DirectionalLight(Pga3dVector.y, Illuminance(1, 1, 1)))
      val smoke = scope(new TestSmoke(new SmokeMotion(4096), glsl, below))
      val ways = ArraySeq.tabulate(50)(i => TestSmoke.way(display, 0.01 * i, 0.1, 10))
      for (answer <- ArraySeq(EnvironmentAsker.radiance, EnvironmentAsker.illuminance, EnvironmentAsker.air, EnvironmentAsker.left)) {
        val with_ = scope(new EnvironmentAsker(glsl, smoke.environment, answer)).askFrom(ArraySeq(display), ways)
        assert(with_ == scope(new EnvironmentAsker(glsl, below, answer)).askFrom(ArraySeq(display), ways), answer)
      }
    }
  }

  deviceTest("nothing is computed while there is no puff before the eye, and the noise once") {
    withScope { scope =>
      def passes(environment: SmokeEnvironment, isGivenUp: Boolean = false): Seq[String] = {
        val list = device.queue.record("test/passes")(list => environment.write(list, display))
        val record = list.record
        val labels = (0 until record.rowCount).map(record.labelOf).filter(_.startsWith("smoke/"))
        if (isGivenUp) list.close() else device.queue.submit(list).await()
        labels
      }

      def environmentOf(puffs: Puff*): SmokeEnvironment = scope(new TestSmoke(TestPuffs.motion(SmokeKind.tyre, puffs.to(ArraySeq)), glsl)).environment

      assert(passes(environmentOf()).isEmpty)
      assert(passes(environmentOf(TestPuffs.puff(eye + Pga3dVector(0, 0, 400), radius = 1.5, amount = 8))).isEmpty)

      val near = environmentOf(TestPuffs.puff(eye + Pga3dVector(0, 0, 6), radius = 1.5, amount = 8))
      val everyFrame = passes(near, isGivenUp = true).filter(_ != "smoke/noise")
      assert(everyFrame.nonEmpty)
      assert(passes(near) == "smoke/noise" +: everyFrame, "the list with the noise never ran")
      assert(passes(near) == everyFrame)
    }
  }

  deviceTest("two viewpoints of one list see each their own smoke") {
    withScope { scope =>
      val puff = TestPuffs.puff(eye + Pga3dVector(0, 0, 6), radius = 1.5, amount = 8)
      val environment = scope(new TestSmoke(TestPuffs.motion(SmokeKind.tyre, ArraySeq(puff)), glsl)).environment
      val asker = scope(new EnvironmentAsker(glsl, environment, EnvironmentAsker.left))
      val ways = ArraySeq(SkyQuestion(Pga3dVector(0, 0, 1), place = eye - display.origin, metres = 30))
      val aside = TestSmoke.display(eye + Pga3dVector(0.3, 0, 0))
      val alone = ArraySeq(display, aside).map(viewpoint => asker.askFrom(ArraySeq(viewpoint), ways).head)
      assert(asker.askFrom(ArraySeq(display, aside), ways) == alone && alone(0) != alone(1))
    }
  }
}
