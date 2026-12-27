package me.kright.prostor.engine

import me.kright.prostor.light.LightSettings
import org.scalatest.funsuite.AnyFunSuite

class AppQualitySuite extends AnyFunSuite {
  test("the usual one is what settings are at first; the eye, the display and shadows that are off stay") {
    val start = AppSettings(vsync = false, eye = EyeSettings(leastNits = 1, glare = 3))
    assert(AppQuality.Usual.of(start) == start)
    for (quality <- Seq(AppQuality.Light, AppQuality.Finest)) {
      val settings = quality.of(start)
      assert(settings != start && !settings.vsync && settings.eye == start.eye && AppQuality.Usual.of(settings) == start)
      assert(quality.of(AppSettings(light = LightSettings(sun = null, lamps = null))).light.sun == null)
    }
  }
}
