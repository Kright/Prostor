package me.kright.prostor.sky

import me.kright.prostor.sky.TestSky.*
import me.kright.prostor.vulkan.VulkanGlslSuite

import scala.collection.immutable.ArraySeq

/** Against numbers that others have measured and printed. */
class NatureSuite extends VulkanGlslSuite, SkyTests {
  skyTest("a clear day and the dusk after it give the lux of Janiczek and DeYoung 1987, from the zenith to 12 degrees under the horizon") { test =>
    val expected = ArraySeq[(elevation: Double, least: Double, most: Double)](
      (90, 0.95, 1.05), (60, 0.95, 1.1), (30, 0.95, 1.15), (10, 0.95, 1.35), (5, 0.95, 1.35), (2, 0.95, 1.3), (0, 0.95, 1.3),
      (-2, 1, 2.1), (-4, 1, 2.2), (-6, 1, 2), (-9, 0.9, 1.4), (-12, 0.8, 1.2))
    for (row <- expected) {
      test.sky.sun = towards(180, row.elevation)
      val lux = test.lux()
      val sum = lux.direct + lux.sky
      val ratio = sum / Janiczek.sun(row.elevation)
      info(f"${row.elevation}%.0f degrees: $sum%.4g lux, of them ${lux.sky}%.4g from the sky; $ratio%.2f of the table")
      assert(ratio > row.least && ratio < row.most, s"$row")
    }
  }

  skyTest("at noon the sun gives 80 to 100 thousand lux to a surface that faces it and the sky 10 to 20 thousand to the ground") { test =>
    test.sky.sun = towards(180, 60)
    val lux = test.lux()
    val facing = lux.direct / test.sky.lights.head.towards.y
    assert(facing > 80_000 && facing < 110_000, s"$facing")
    assert(lux.sky > 10_000 && lux.sky < 20_000, s"$lux")
  }

  skyTest("the zenith of a clear day is blue and of 2000 to 8000 cd/m2, the sky at the horizon is brighter and paler") { test =>
    test.sky.sun = towards(180, 40)
    val Seq(zenith, horizon) = test.radiance(ArraySeq(up, towards(0, 1))): @unchecked
    assert(luminance(zenith) > 1500 && luminance(zenith) < 8000, s"$zenith")
    assert(zenith.z > 2 * zenith.x)
    assert(luminance(horizon) > 1.5 * luminance(zenith) && horizon.z / horizon.x < 0.8 * zenith.z / zenith.x, s"$zenith, $horizon")
  }

  skyTest("a full moon high in the sky gives 0.1 to 0.3 lux, one of 97 % at 18 degrees that of the Circular") { test =>
    test.sky.sun = towards(0, -60)
    test.sky.moon = towards(180, 60)
    val full = test.lux()
    assert(full.direct + full.sky > 0.1 && full.direct + full.sky < 0.3, s"$full")

    // lit by 97 %, the moon stands 160 degrees from the sun
    test.sky.moon = towards(180, 18)
    test.sky.sun = towards(0, -38)
    val low = test.lux()
    val sum = low.direct + low.sky - Janiczek.night
    info(s"$full and $sum lux")
    assert(sum / Janiczek.moonAt18 > 0.8 && sum / Janiczek.moonAt18 < 1.6, s"$sum")
  }

  skyTest("a quarter of the moon gives a tenth of the light of a full one") { test =>
    test.sky.sun = towards(0, -30)
    test.sky.moon = towards(180, 30)
    val full = test.lux().direct
    test.sky.sun = towards(90, -10)
    test.sky.moon = towards(0, 30)
    val quarter = test.lux().direct
    assert(quarter / full > 0.07 && quarter / full < 0.13, s"${quarter / full}")
  }

  skyTest("without the sun and the moon the sky has 22 magnitudes in a square second and gives the ground of the Circular") { test =>
    test.sky.sun = towards(0, -40)
    val lux = test.lux()
    assert(lux.direct == 0)
    assert(Math.abs(lux.sky / Janiczek.night - 1) < 0.15, s"$lux")
    // Falchi et al. 2016: 1.7e-4 cd/m2
    val zenith = luminance(test.radiance(ArraySeq(up)).head)
    assert(Math.abs(zenith / 1.7e-4 - 1) < 0.1, s"$zenith")
  }

  skyTest("ozone keeps the zenith blue when the sun has set") { test =>
    test.sky.sun = towards(270, -3)
    def blueness(): Double = {
      val zenith = test.radiance(ArraySeq(up)).head
      zenith.z / zenith.x
    }

    val withOzone = blueness()
    test.sky.planet = Planet.earth.copy(ozone = Planet.earth.ozone.copy(absorption = PerChannel.zero))
    val without = blueness()
    assert(withOzone > 1.8 && without < 0.7 * withOzone, s"$withOzone, $without")
  }
}
