package me.kright.prostor.stars

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.sky.{Almanac, Star}
import org.scalatest.funsuite.AnyFunSuite

import java.time.Instant

/** The examples of `stars/README.md`. */
class StarsReadmeSuite extends AnyFunSuite {
  test("Sirius stands low in the south-east over Moscow on a winter evening") {
    val stars = BrightStars.load()
    val moscow = Almanac(latitude = 0.973, longitude = 0.657).at(Instant.parse("2026-12-24T20:00:00Z"))
    val sirius = moscow.fromEquator.sandwich(stars(0).towards)

    assert(sirius.x > 0.3 && sirius.z > 0.7 && sirius.y > 0.1 && sirius.y < 0.3)
  }

  test("the Sea of Crises is dark, and over Moscow on that evening it is to the upper right") {
    val face = MoonFace.load()
    val moon = Almanac(latitude = 0.973, longitude = 0.657).at(Instant.parse("2026-12-24T17:00:00Z")).moon.nn
    val seaOfCrises = Star.towards(rightAscension = 1.03, declination = 0.3)
    val dark = face.at(seaOfCrises)
    val overHead = moon.turn.sandwich(seaOfCrises)

    assert(dark < 0.7)
    val right = Pga3dVector.crossRightHanded(moon.towards, Pga3dVector(0, 1, 0)).normalizedByNorm
    val up = Pga3dVector.crossRightHanded(right, moon.towards)
    assert((overHead antiDotI right) > 0.3 && (overHead antiDotI up) > 0.6)
  }
}
