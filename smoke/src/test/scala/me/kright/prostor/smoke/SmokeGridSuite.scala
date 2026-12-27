package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.TestCameras
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq
import scala.util.Random

class SmokeGridSuite extends VulkanGlslSuite {
  private val settings = SmokeSettings()
  private val eye = Pga3dPoint(1003.3, 1.4, -2041.9)

  /** the density at a place, of an environment and all that is asked of it */
  private def densityOf(motion: SmokeMotion)(using VulkanDevice): SmokeProbe = new SmokeProbe(motion, glsl,
    "vec4(smokeOfGrid(SmokeSeenRef(push.sky).at[0].cells, SmokeSeenRef(push.sky).at[0].density, from.place, vec4(0.0)).x)")

  private def densities(probe: SmokeProbe, eye: Pga3dPoint, places: ArraySeq[Pga3dPoint]): ArraySeq[Double] = probe.ask(TestCameras.at(eye), places).map(_.x)

  /** by level, m² */
  private def amounts(motion: SmokeMotion)(using VulkanDevice): ArraySeq[Double] = withScope { scope =>
    val environment = scope(new SmokeEnvironment(motion, TestSmoke.black, lamps = null, glsl))
    device.queue.run("test")(list => environment.write(list, TestCameras.at(eye)))
    val image = environment.drawers(0).grid.density
    val readback = scope(new VulkanReadback("test/density", 2L * image.info.width * image.info.height))
    device.queue.run("test/read")(list => list.read(image.whole, readback))
    val halves = readback.await()
    val levelSize = image.info.width * image.info.height / environment.drawers(0).grid.levels
    ArraySeq.tabulate(environment.drawers(0).grid.levels) { level =>
      val cell = settings.firstCell * Math.pow(3, level)
      (0 until levelSize).map(i => java.lang.Float.float16ToFloat(halves.getAtIndex(ValueLayout.JAVA_SHORT, level * levelSize + i)).toDouble).sum * cell * cell * cell
    }
  }

  deviceTest("each level holds the whole amount of the puffs, however fine they are for its cells") {
    val random = new Random(7)
    val puffs = TestPuffs.strewn(random, 300, eye + Pga3dVector(0, 0.4, 0), wide = 6)
    val exact = puffs.map(_.amount).sum
    for ((amount, level) <- amounts(TestPuffs.motion(SmokeKind.tyre, puffs)).zipWithIndex) {
      assert(Math.abs(amount / exact - 1) < 0.02, s"level $level")
    }
    for (_ <- 0 until 5) {
      val one = TestPuffs.strewn(random, 1, eye, wide = 5)
      for ((amount, level) <- amounts(TestPuffs.motion(SmokeKind.tyre, one)).zipWithIndex) {
        assert(Math.abs(amount / one.head.amount - 1) < (if (level == 0) 0.18 else 0.05), s"level $level")
      }
    }
  }

  deviceTest("the last of thousands are not lost") {
    val random = new Random(9)
    val near = TestPuffs.strewn(random, 2048, eye, wide = 3).map(_.copy(amount = 0.001))
    val far = TestPuffs.strewn(random, 32, eye + Pga3dVector(8, 0, 0), wide = 0.5).map(_.copy(amount = 1))
    for (amount <- amounts(TestPuffs.motion(SmokeKind.tyre, near ++ far))) assert(Math.abs(amount / 34 - 1) < 0.03)
  }

  deviceTest("between its cells it is the density of the puffs, a little wider, and nothing of it changes when the eye goes on and the grid after it") {
    val random = new Random(8)
    val puffs = TestPuffs.strewn(random, 40, eye + Pga3dVector(2, 0, 0), wide = 5).map(_.copy(radius = 1.6))
    withScope { scope =>
      val asker = scope(densityOf(TestPuffs.motion(SmokeKind.tyre, puffs)))
      val places = ArraySeq.fill(500)(eye + Pga3dVector(random.between(-3.0, 7.0), random.between(-1.0, 1.5), random.between(-5.0, 5.0)))

      def seenFrom(point: Pga3dPoint): ArraySeq[Double] = densities(asker, point, places)

      val before = seenFrom(eye)
      val exact = places.map(place => puffs.map { puff =>
        val radius = Math.hypot(puff.radius, 1.2 * settings.firstCell)
        val inside = Math.max(1 - (place - puff.center).normSquare / (radius * radius), 0)
        puff.amount / (Puff.volume * radius * radius * radius) * inside * inside
      }.sum)
      val error = Math.sqrt(before.zip(exact).map((a, b) => (a - b) * (a - b)).sum / places.size) / (exact.sum / places.size)
      info(s"rms $error of the mean")
      assert(error < 0.07)

      for (step <- ArraySeq(Pga3dVector(0.4, 0, 0), Pga3dVector(1.4, 0, 0), Pga3dVector(0, 0, -1.4), Pga3dVector(2.9, 0.3, 1.6))) {
        for ((a, b) <- seenFrom(eye + step).zip(before)) assert(Math.abs(a - b) < 0.002 * exact.max, step)
      }
    }
  }

  deviceTest("from a level to the next one it goes over evenly") {
    withScope { scope =>
      val wide = TestPuffs.puff(eye + Pga3dVector(10, 0, 0), radius = 12, amount = 100)
      val places = ArraySeq.tabulate(50)(i => eye + Pga3dVector(8 + 0.1 * i, 0, 0))
      for ((found, place) <- densities(scope(densityOf(TestPuffs.motion(SmokeKind.tyre, ArraySeq(wide)))), eye, places).zip(places)) {
        val inside = 1 - (place - wide.center).normSquare / 144
        assert(Math.abs(found / (100 / (Puff.volume * 12 * 12 * 12) * inside * inside) - 1) < 0.05, place)
      }
    }
  }

  deviceTest("an eye high over the ground has fine cells above it as well") {
    withScope { scope =>
      val high = Pga3dPoint(3.3, 400, -41.9)
      val asker = scope(new SmokeProbe(TestPuffs.motion(SmokeKind.tyre, ArraySeq(TestPuffs.puff(high, radius = 1, amount = 1))), glsl,
        "vec4(smokeLevelShare(SmokeSeenRef(push.sky).at[0].cells.levels.at[0], from.place))"))
      for (up <- ArraySeq(-1.3, 0.0, 1.3)) assert(densities(asker, high, ArraySeq(high + Pga3dVector(0, up, 0))).head > 0, up)
    }
  }

  deviceTest("one far away is in the coarse levels alone, and beyond all of them is nothing") {
    withScope { scope =>
      val places = ArraySeq(20.0, 60.0, 200.0, 300.0).map(metres => eye + Pga3dVector(metres, 0, 0))
      val seen = densities(scope(densityOf(TestPuffs.motion(SmokeKind.tyre, places.map(TestPuffs.puff(_, radius = 3, amount = 30))))), eye, places)
      assert(seen(0) > seen(1) && seen(1) > seen(2) && seen(2) > 0.001 && seen(3) == 0)
    }
  }
}
