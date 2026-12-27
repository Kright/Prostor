package me.kright.prostor.sky

import org.scalatest.funsuite.AnyFunSuite

class SkyClockSuite extends AnyFunSuite {
  test("an hour goes by the pace, over midnight into the next day and back") {
    val clock = new SkyClock(latitude = 0.7, dayOfYear = 100, solarHour = 23.5, pace = 60)
    clock.advance(seconds = 60)
    assert(clock.dayOfYear == 101 && Math.abs(clock.solarHour - 0.5) < 1e-9)
    clock.solarHour -= 1
    clock.advance(seconds = 0)
    assert(clock.dayOfYear == 100 && Math.abs(clock.solarHour - 23.5) < 1e-9)
    clock.pace = 0
    clock.advance(seconds = 1000)
    assert(Math.abs(clock.solarHour - 23.5) < 1e-9)
  }

  test("its heavens are those over the place at the hour, with the moon of the almanac or of a phase, and one and the same while nothing changes") {
    val clock = new SkyClock(latitude = 0.7, dayOfYear = 100, solarHour = 21)
    assert(clock.heavens.equals(Heavens.over(0.7, 100, 21)) && (clock.heavens eq clock.heavens))
    clock.moonPhase = 0.5
    assert(clock.heavens.equals(Heavens.over(0.7, 100, 21).withMoon(0.5)))
    assert((clock.heavens.moon.nn.towards + clock.heavens.sun).norm < 1e-9)
    clock.moonPhase = null
    clock.latitude = 0.5
    clock.dayOfYear = 300
    assert(clock.heavens.equals(Heavens.over(0.5, 300, 21)))
  }

  test("a sky with a clock has the heavens of the clock at any time and lets nobody else set them; one without has those of the program") {
    val clock = new SkyClock(latitude = 0.7, dayOfYear = 100, solarHour = 12, pace = 3600)
    val sky = new EarthSky(clock)
    assert(sky.clock.nn.equals(clock) && (sky.heavens eq clock.heavens))
    sky.advance(seconds = 2)
    assert(clock.solarHour == 14 && sky.heavens == Heavens.over(0.7, 100, 14))
    clock.solarHour = 3
    assert(sky.heavens == Heavens.over(0.7, 100, 3))
    val night = Heavens.over(0.7, 100, 0)
    assert(intercept[IllegalStateException](sky.heavens = night).getMessage.nn.contains("clock") && (sky.heavens eq clock.heavens))

    val ofProgram = new EarthSky(clock.heavens)
    ofProgram.heavens = night
    assert(ofProgram.clock == null && (ofProgram.heavens eq night))
  }
}
