package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.TestCameras
import me.kright.prostor.sky.TestSky.{kelvin, luminance, towards, up}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class CloudsSuite extends VulkanGlslSuite, SkyTests {
  private val around = for (elevation <- ArraySeq(-60, -5, 1, 4, 15, 40, 80); azimuth <- 0 until 360 by 30) yield towards(azimuth, elevation)
  /** over a tile and more */
  private val places = ArraySeq.tabulate(1024)(i => Pga3dPoint((i % 32) * 750.0, 0, (i / 32) * 750.0))

  private def cloudyTest(name: String, clouds: Clouds, detail: CloudsDetail = TestSky.detail)(body: VulkanDevice ?=> TestSky => Unit): Unit = deviceTest(name) {
    withScope(scope => body(scope(new TestSky(glsl, clouds, detail))))
  }

  /** without the thin layer */
  private def heaps(cover: Double): Clouds = Clouds(cover, high = HighClouds(cover = 0))

  cloudyTest("without clouds it is the clear sky bit for bit, in light, air and shadow; clouds change them all, and are taken back", Clouds.none) { cloudy =>
    withScope { scope =>
      val clear = scope(new TestSky(glsl))
      val ways = around.map(direction => (direction, 5000.0))
      for (sky <- ArraySeq(clear, cloudy)) sky.sky.sun = towards(200, 30)

      def answers(sky: TestSky): ArraySeq[ArraySeq[Pga3dVector]] =
        ArraySeq(sky.radiance(around, withDiscs = true), sky.radiance(around, roughness = 0.4), sky.illuminance(around), sky.air(ways))
      val expected = answers(clear)
      assert(answers(cloudy) == expected && cloudy.through(places).forall(_ == 1))
      cloudy.show(Clouds(0.6))
      for ((seen, before) <- answers(cloudy).zip(expected)) assert(seen.zip(before).count((a, b) => Math.abs(a.y / b.y - 1) > 0.1) > around.size / 4)
      assert(cloudy.through(places).count(_ < 0.5) > 200)
      cloudy.cloudy.clouds = Clouds.none
      assert(answers(cloudy) == expected)
    }
  }

  cloudyTest("the shadow covers more of the ground with the cover, all of it in the end", Clouds.none) { cloudy =>
    cloudy.sky.sun = towards(180, 80)
    val covered = for (cover <- ArraySeq(0.2, 0.4, 0.7, 0.9, 1.0)) yield {
      cloudy.show(heaps(cover))
      cloudy.through(places).count(_ < 0.5) / places.size.toDouble
    }
    info(covered.map(share => f"$share%.2f").mkString(" "))
    for ((share, expected) <- covered.zip(ArraySeq(0.2, 0.4, 0.7, 0.9, 1.0))) assert(Math.abs(share - expected) < 0.11, covered)
  }

  cloudyTest("by a low sun the shadow goes evenly up a slope, as its disc makes it, and there still are places in the sun and in the shadow", heaps(0.4), CloudsDetail(side = 1024)) { cloudy =>
    for (elevation <- ArraySeq(1.5, 3.0, 6.0)) {
      cloudy.sky.sun = towards(265, elevation)
      cloudy.show(cloudy.cloudy.clouds)
      val slopes = for (i <- ArraySeq.range(0, 16)) yield cloudy.through(ArraySeq.tabulate(100)(k => Pga3dPoint((i % 4) * 6000.0, 2.0 * k, (i / 4) * 6000.0)))
      val steps = slopes.map(slope => (1 until slope.size).map(k => Math.abs(slope(k) - slope(k - 1))).max)
      assert(steps.max < 0.035, s"in 2 m of height by a sun at $elevation, whose disc is 100 m wide there or more")
      assert(slopes.flatten.max > slopes.flatten.min + 0.4, s"by a sun at $elevation")
    }
  }

  cloudyTest("the light on a surface is that of all that is seen, under any cover", Clouds.none) { cloudy =>
    val directions = ArraySeq.tabulate(4000) { i =>
      val y = (i + 0.5) / 4000
      val aside = Math.sqrt(1 - y * y)
      Pga3dVector(aside * Math.cos(2.399963 * i), y, aside * Math.sin(2.399963 * i))
    }
    for (elevation <- ArraySeq(50, 2); cover <- ArraySeq(0.4, 0.8, 1.0)) {
      cloudy.sky.sun = towards(180, elevation)
      cloudy.show(Clouds(cover))
      val seen = cloudy.radiance(directions)
      val sum = directions.indices.map(i => luminance(seen(i)) * directions(i).y).sum * 2 * Math.PI / directions.size
      val lux = luminance(cloudy.illuminance(ArraySeq(up)).head)
      assert(Math.abs(sum / lux - 1) < 0.02, s"$elevation, $cover: $sum of $lux")
    }
  }

  cloudyTest("clouds take next to nothing, so light under a full cover has the colour of that above it and a fifth of its amount or more", heaps(1)) { cloudy =>
    withScope { scope =>
      val clear = scope(new TestSky(glsl))
      for (elevation <- ArraySeq(58, 32)) {
        for (sky <- ArraySeq(clear, cloudy)) sky.sky.sun = towards(180, elevation)
        val (below, above) = (cloudy.whole(), clear.whole(height = 2200))
        info(f"the sun at $elevation: ${luminance(below)}%.0f lux of ${kelvin(below)}%.0f K under ${luminance(above)}%.0f lux of ${kelvin(above)}%.0f K")
        assert(Math.abs(kelvin(below) / kelvin(above) - 1) < 0.05)
        assert(luminance(below) > 0.2 * luminance(above) && luminance(below) < 0.5 * luminance(above))
      }
    }
  }

  cloudyTest("a low sun glows in the haze between clouds and not under a full cover, and what it lights is warm", Clouds.none) { cloudy =>
    cloudy.sky.sun = towards(270, 1)
    // of the haze under the sun over that of the other side
    def glow(): Double = {
      val both = cloudy.radiance(ArraySeq(towards(270, 3), towards(90, 3))).map(luminance)
      both(0) / both(1)
    }
    assert(glow() > 10)
    cloudy.show(heaps(0.3))
    assert(glow() > 5)
    cloudy.show(heaps(1))
    assert(glow() < 1.2)
    val ways = ArraySeq((towards(270, 0), 5000.0), (towards(90, 0), 5000.0))
    val hazes = cloudy.air(ways).map(luminance)
    assert(Math.abs(hazes(0) / hazes(1) - 1) < 0.2, hazes)

    cloudy.sky.sun = towards(270, 5)
    cloudy.show(heaps(0.5))
    val high = (0 until 360 by 10).map(azimuth => cloudy.radiance(ArraySeq(towards(azimuth, 40))).head)
    assert(kelvin(high.maxBy(luminance)) < 4500)
  }

  cloudyTest("clouds are lit by the moon at night, and are dark before the glow after sunset", Clouds.none) { cloudy =>
    val zenith = for (azimuth <- ArraySeq.range(0, 360, 10)) yield towards(azimuth, 50)
    def mean(): Double = cloudy.radiance(zenith).map(luminance).sum / zenith.size

    cloudy.sky.sun = towards(300, -25)
    cloudy.show(heaps(0.5))
    val dark = mean()
    cloudy.sky.moon = towards(180, 40)
    cloudy.show(heaps(0.5))
    val lit = mean()
    cloudy.show(Clouds.none)
    assert(lit > 5 * dark && lit > 1.5 * mean(), s"$dark $lit ${mean()}")

    cloudy.sky.moon = null
    cloudy.sky.sun = towards(300, -5)
    val glow = ArraySeq(towards(300, 8))
    val before = luminance(cloudy.radiance(glow).head)
    cloudy.show(heaps(1))
    assert(luminance(cloudy.radiance(glow).head) < 0.5 * before)
  }

  cloudyTest("the wind carries the shadow and the clouds on alike", heaps(0.5).copy(wind = Pga3dVector(12, 0, -7))) { cloudy =>
    cloudy.sky.sun = towards(120, 40)
    val shadow = cloudy.through(places)
    val seen = cloudy.radiance(around)
    cloudy.cloudy.advance(300)
    val moved = Pga3dVector(12, 0, -7) * 300
    val later = cloudy.through(places.map(_ + moved))
    assert(shadow.zip(later).forall((a, b) => Math.abs(a - b) < 0.02))
    assert(cloudy.through(places).zip(shadow).count((a, b) => Math.abs(a - b) > 0.5) > 100)
    // 3.6 km on, all of them are others
    cloudy.show(cloudy.cloudy.clouds)
    assert(cloudy.radiance(around).zip(seen).count((a, b) => Math.abs(a.y / b.y - 1) > 0.1) > 20)
  }

  cloudyTest("nothing jumps while clouds are drawn anew part by part: a car at 80 m/s, a list for each 120th of a second", heaps(0.4), CloudsDetail(side = 1024, seconds = 0.25)) { cloudy =>
    cloudy.sky.sun = towards(200, 35)
    val ahead = for (elevation <- ArraySeq(8, 20, 45, 70); azimuth <- 0 until 360 by 20) yield towards(azimuth, elevation)
    val frames = for (i <- 0 until 100) yield {
      cloudy.cloudy.advance(1.0 / 120)
      // an origin at a whole metre is what `Viewpoint` takes
      cloudy.radianceFrom(ahead, Pga3dPoint(80.0 * i / 120, 0, 0)).map(luminance) :+ luminance(cloudy.illuminance(ArraySeq(up)).head)
    }
    val steps = for (i <- 1 until frames.size) yield frames(i).zip(frames(i - 1)).map((now, before) => Math.abs(now / before - 1))
    val means = steps.map(step => step.sum / step.size)
    info(f"a mean step of ${100 * means.sum / means.size}%.2f %%, ${100 * means.max}%.2f %% at most")
    assert(means.max < 0.015)
  }

  cloudyTest("a rough surface sees no line at the horizon, under clouds and without", Clouds.none) { cloudy =>
    cloudy.sky.sun = towards(270, 3)
    for (clouds <- ArraySeq(Clouds.none, Clouds(0.5))) {
      cloudy.show(clouds)
      for (roughness <- ArraySeq(0.25, 0.5, 1.0); azimuth <- ArraySeq(0, 180, 225, 262, 270)) {
        val near = cloudy.radiance(ArraySeq.tabulate(21)(i => towards(azimuth, (i - 10) * 0.05)), roughness = roughness).map(luminance)
        for (i <- 1 until near.size) assert(Math.abs(near(i) / near(i - 1) - 1) < 0.03, s"$clouds $roughness $azimuth $near")
      }
    }
  }

  cloudyTest("a thin veil before a low sun fades out and has no edge", Clouds(cover = 0), CloudsDetail()) { cloudy =>
    withScope { scope =>
      val clear = scope(new TestSky(glsl))
      for (sky <- ArraySeq(clear, cloudy)) sky.sky.sun = towards(270, 2)
      val lines = for (elevation <- ArraySeq(8, 12, 16, 20, 25, 30, 40)) yield {
        val directions = ArraySeq.tabulate(321)(i => towards(190 + 0.5 * i, elevation))
        cloudy.radiance(directions).zip(clear.radiance(directions)).map((a, b) => luminance(a) / luminance(b) - 1)
      }
      // nothing of it here, and a tenth of the light of the sky within two degrees
      val edges = lines.map(line => (4 until line.size - 4).count(i => Math.abs(line(i)) < 0.002 && line.slice(i - 4, i + 5).max > 0.1))
      assert(edges.sum == 0 && lines.forall(_.max > 0.1), s"$edges")
    }
  }

  cloudyTest("from a height the far clouds go down to the horizon, which is under the horizontal, and are no strips there", heaps(0.4), CloudsDetail()) { cloudy =>
    cloudy.sky.sun = towards(270, 30)
    val low = cloudy.radiance(ArraySeq.tabulate(1200)(i => towards(0.1 * i, -0.6)), height = 1000).map(luminance)
    val most = (1 until low.size).map(i => Math.abs(low(i) / low(i - 1) - 1)).max
    assert(most < 0.02, s"$most")
  }

  cloudyTest("two far viewpoints of one list see the clouds over each of them", heaps(0.5)) { cloudy =>
    cloudy.sky.sun = towards(180, 45)
    val (here, there) = (TestCameras.at(Pga3dPoint(0, 0, 0)), TestCameras.at(Pga3dPoint(9000, 0, 0)))
    val both = cloudy.radianceOf(ArraySeq(here, there), around)
    for ((viewpoint, i) <- ArraySeq(here, there).zipWithIndex) withScope { scope =>
      val alone = scope(new TestSky(glsl, heaps(0.5)))
      alone.sky.sun = towards(180, 45)
      assert(alone.radianceOf(ArraySeq(viewpoint), around).head == both(i))
    }
    assert(both(0).zip(both(1)).count((a, b) => Math.abs(a.y / b.y - 1) > 0.1) > 20)
  }
}
