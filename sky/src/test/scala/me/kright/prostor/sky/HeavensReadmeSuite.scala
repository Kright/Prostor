package me.kright.prostor.sky

import org.scalatest.funsuite.AnyFunSuite

import java.time.Instant

/** The example of `sky/README.md`, "The time". */
class HeavensReadmeSuite extends AnyFunSuite {
  test("an evening of autumn, and Moscow in December with Mars up") {
    val evening = Heavens.over(latitude = 0.97, dayOfYear = 265, solarHour = 21.5)
    val moonlit = evening.withMoon(phase = 0.5)

    val moscow = Almanac(latitude = 0.973, longitude = 0.657)
    val real = moscow.at(Instant.parse("2026-12-24T20:00:00Z"))

    val mars = real.planets(BrightPlanet.Mars.ordinal)
    val overHorizon = real.fromEquator.sandwich(mars.towards).y > 0

    assert(evening.sun.y < -0.3 && moonlit.moon.nn.towards.y > 0.3)
    assert(real.sun.y < -0.7)
    assert(overHorizon)
  }

  private def show(sky: SkyEnvironment, real: Heavens): Unit = {
    sky.heavens = real
  }
}
