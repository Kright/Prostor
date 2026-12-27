package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.sky.TestSky.towards
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** the time of a world that goes many times faster than ours, as in a game: the sun goes down before the eyes */
class DuskSuite extends VulkanGlslSuite {
  private val eye = Pga3dPoint(0, 2, 0)
  private val around = for (elevation <- ArraySeq(-10, 3, 8, 15, 30, 50, 80); azimuth <- 15 until 360 by 30) yield towards(azimuth, elevation)
  /** they stand, or a cloud that goes by is a change too */
  private val clouds = Clouds(cover = 0.38, base = 1100, thickness = 700, wind = Pga3dVector.zero, high = HighClouds(cover = 0.45, wind = Pga3dVector.zero))

  private def duskTest(name: String, clouds: Clouds | Null)(body: VulkanDevice ?=> TestSky => Unit): Unit = deviceTest(name) {
    assume(clouds == null || !device.physical.driver.startsWith("llvmpipe"), "it draws clouds for minutes")
    withScope(scope => body(scope(new TestSky(glsl, clouds))))
  }

  /** in September at 38 degrees to the north, a waxing moon in the south */
  private def set(sky: TestSky, hour: Double): Unit = sky.sky.heavens = Heavens.over(latitude = 0.66, dayOfYear = 258, solarHour = hour).withMoon(phase = 0.36)

  /** red, green and blue of all directions, in steps of 8 bits by a tone that shows the mean of them at a half */
  private def shown(sky: TestSky): ArraySeq[Double] = {
    val nits = sky.behind(eye, around).flatMap(light => ArraySeq(light.x, light.y, light.z))
    val mean = nits.sum / nits.size
    nits.map(light => 116 * Math.log(light / mean + 0.03))
  }

  /** how much more than twice what its neighbours do the worst frame changes */
  private def worstOf(frames: ArraySeq[ArraySeq[Double]]): (excess: Double, frame: Int, change: Double) = {
    val changes = frames.zip(frames.tail).map((before, now) => before.zip(now).map((a, b) => b - a))
    val worst = for (i <- ArraySeq.range(1, changes.size - 1); way <- changes(i).indices) yield {
      val beside = Math.max(Math.abs(changes(i - 1)(way)), Math.abs(changes(i + 1)(way)))
      (excess = Math.abs(changes(i)(way)) - 2 * beside, frame = i + 1, change = changes(i)(way))
    }
    worst.maxBy(_.excess)
  }

  private def told(name: String, worst: (excess: Double, frame: Int, change: Double)): Unit =
    info(f"$name: frame ${worst.frame} changes by ${worst.change}%.2f of 255, ${worst.excess}%.2f more than twice its neighbours")

  duskTest("while an hour goes by in 100 s, or in 12, no frame of a cloudy sunset changes by more than twice what its neighbours do", clouds) { sky =>
    for ((pace, hour, frames) <- ArraySeq((1, 18.39, 120), (8, 18.2, 150))) {
      sky.cloudy.forgetViews()
      val worst = worstOf(ArraySeq.tabulate(frames) { i =>
        set(sky, hour + i * pace / 60.0 / 100)
        sky.cloudy.advance(pace / 60.0)
        shown(sky)
      })
      told(s"pace $pace", worst)
      assert(worst.excess < 0.5)
    }
  }

  duskTest("clouds lose the sun and get the moon evenly: at their horizontal, where no cloud sees it any more, where the moon begins", clouds) { sky =>
    for (hour <- ArraySeq(18.196, 18.44, 18.66)) {
      val worst = worstOf(ArraySeq.tabulate(80) { i =>
        set(sky, hour + (i - 40) * 0.0004)
        sky.cloudy.forgetViews()
        shown(sky)
      })
      told(s"at $hour", worst)
      assert(worst.excess < 0.5)
    }
  }

  duskTest("the clear sky of dusk goes by less than a third of a step of 8 bits in each of 120 frames a second", null) { sky =>
    val frames = ArraySeq.tabulate(120) { i =>
      set(sky, 18.35 + i / 120.0 / 100)
      shown(sky)
    }
    val most = frames.zip(frames.tail).flatMap((before, now) => before.zip(now).map((a, b) => Math.abs(b - a))).max
    info(f"$most%.2f of 255 at most")
    assert(most < 0.3)
  }

  duskTest("the light of the sun is the same wherever its edge stands between two pixels", null) { sky =>
    val pixel = Planet.earth.moonRadius / 4
    val sums = for (shift <- ArraySeq.tabulate(10)(i => 0.1 * i * pixel)) yield {
      sky.sky.sun = towards(180, 40 + Math.toDegrees(shift))
      val pixels = for (y <- -8 to 8; x <- -8 to 8) yield towards(180 + Math.toDegrees(x * pixel / Math.cos(Math.toRadians(40))), 40 + Math.toDegrees(y * pixel))
      sky.behind(eye, pixels.to(ArraySeq)).map(_.y).sum
    }
    info(f"${100 * (sums.max / sums.min - 1)}%.2f %%")
    assert(sums.max / sums.min < 1.015)
  }
}
