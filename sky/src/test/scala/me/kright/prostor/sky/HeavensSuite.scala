package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.sky.HorizonsSky.{degreesBetween, direction}
import org.scalatest.funsuite.AnyFunSuite

import java.time.Instant
import scala.collection.immutable.ArraySeq

class HeavensSuite extends AnyFunSuite {
  private def degreesUp(towards: Pga3dVector): Double = Math.toDegrees(Math.asin(towards.y))

  private def degrees(value: Double): Double = Math.toRadians(value)

  test("at 12 hours of the sun it is due south at its highest, 23.4 degrees over the equator in June and as much under it in December") {
    for ((day, declination) <- Seq((172, 23.44), (355, -23.44), (79, -0.2)); latitude <- Seq(55.0, 30.0)) {
      val sun = Heavens.over(degrees(latitude), day, solarHour = 12).sun
      assert(degreesBetween(sun, direction(azimuth = 180, elevation = 90 - latitude + declination)) < 0.3, s"$day, $latitude")
      assert(Math.abs(sun.x) < 1e-9)
    }
  }

  test("the brighter by luminance comes first, while a red sun goes down before a full moon") {
    val moon = direction(azimuth = 90, elevation = 30)
    val firsts = ArraySeq.tabulate(400) { i =>
      val sun = direction(azimuth = 270, elevation = -0.6 - i * 0.002)
      val lights = SkyEnvironment.lightsAt(Planet.earth, Heavens(sun, Moon.facing(moon, north = Pga3dVector(0, 1, 0))))
      assert(lights.map(_.illuminance.luminance) == lights.map(_.illuminance.luminance).sorted.reverse, s"$i: $lights")
      Math.signum(lights.head.towards.x)
    }
    assert(firsts.head == -1 && firsts.last == 1)
  }

  test("the hours of the sun are 15 degrees around the pole") {
    val latitude = degrees(50)
    val pole = Pga3dVector(0, Math.sin(latitude), -Math.cos(latitude))
    for (hour <- Seq(0.0, 3.5, 6.0, 11.0, 17.25, 21.0, 24.0, 30.0, 48.0)) {
      val sun = Heavens.over(latitude, dayOfYear = 172, hour).sun
      val aside = sun - pole * (sun antiDotI pole)
      val toMeridian = Pga3dVector(0, Math.cos(latitude), Math.sin(latitude))
      val turned = Math.atan2(-aside.x, aside antiDotI toMeridian)
      assert(Math.abs(Math.IEEEremainder(turned - (hour - 12) * Math.PI / 12, 2 * Math.PI)) < 1e-9, s"$hour")
    }
  }

  test("an hour over 24 is one of the next day, and nothing jumps at midnight or at the end of the year") {
    val latitude = 0.9
    val next = Heavens.over(latitude, dayOfYear = 173, solarHour = 0.5)
    val over = Heavens.over(latitude, dayOfYear = 172, solarHour = 24.5)
    assert((next.sun - over.sun).norm < 1e-9 && (next.moon.nn.towards - over.moon.nn.towards).norm < 1e-9)

    for (day <- Seq(172, 365)) {
      val before = Heavens.over(latitude, day, solarHour = 23.999)
      val after = Heavens.over(latitude, day + 1, solarHour = 0.001)
      assert(degreesBetween(before.sun, after.sun) < 0.04)
      assert(degreesBetween(before.moon.nn.towards, after.moon.nn.towards) < 0.04)
      assert(degreesBetween(before.fromEquator.axisX, after.fromEquator.axisX) < 0.04)
    }
  }

  test("the simple sky is a real one: that of a place where the sun stands so at that moment") {
    val simple = Heavens.over(latitude = 0.7, dayOfYear = 172, solarHour = 22)
    val moment = Instant.parse("2026-06-21T22:00:00Z")
    val real = (-1000 to 1000).map(i => Almanac(0.7, i * 1e-4).at(moment)).minBy(heavens => (heavens.sun - simple.sun).norm)
    assert(degreesBetween(real.sun, simple.sun) < 0.004)
    assert(degreesBetween(real.moon.nn.towards, simple.moon.nn.towards) < 0.004)
    for (i <- real.planets.indices) assert(degreesBetween(real.fromEquator.sandwich(real.planets(i).towards), simple.fromEquator.sandwich(simple.planets(i).towards)) < 0.004)
  }

  test("the north star stands in the north as high as the latitude, at any hour") {
    val polaris = Star.towards(degrees(37.95), degrees(89.26))
    for (hour <- 0 to 24 by 3; day <- Seq(1, 200)) {
      val towards = Heavens.over(degrees(56), day, hour).fromEquator.sandwich(polaris)
      assert(degreesBetween(towards, direction(azimuth = 0, elevation = 56)) < 0.8)
    }
  }

  test("a moon by its phase: new is with the sun, full is against it, the first quarter stands in the south at sunset and the last at sunrise") {
    val latitude = degrees(45)
    for (day <- Seq(1, 80, 172, 266); hour <- Seq(0.0, 7.0, 18.0)) {
      val heavens = Heavens.over(latitude, day, hour)
      def lit(phase: Double): Double = (1 - (heavens.sun antiDotI heavens.withMoon(phase).moon.nn.towards)) / 2

      assert(degreesBetween(heavens.withMoon(0).moon.nn.towards, heavens.sun) < 1e-6)
      assert(Math.abs(lit(0.25) - 0.5) < 1e-9 && lit(0.5) > 0.999999 && Math.abs(lit(0.75) - 0.5) < 1e-9)
      assert(heavens.withMoon(0.3).sun == heavens.sun)
    }
    // at an equinox the way of the sun leans by 23 degrees to the equator, so the quarter is not due south to the degree
    val evening = Heavens.over(latitude, dayOfYear = 80, solarHour = 18).withMoon(0.25).moon.nn.towards
    val morning = Heavens.over(latitude, dayOfYear = 80, solarHour = 6).withMoon(0.75).moon.nn.towards
    assert(evening.z > 0.3 && Math.abs(evening.x) < 0.05 && degreesUp(evening) > 60)
    assert(morning.z > 0.8 && Math.abs(morning.x) < 0.05 && degreesUp(morning) > 20)
  }

  test("over the poles there is a sky too") {
    for (latitude <- Seq(-Math.PI / 2, Math.PI / 2)) {
      val heavens = Heavens.over(latitude, dayOfYear = 172, solarHour = 5).withMoon(0.4)
      assert(Math.abs(heavens.sun.norm - 1) < 1e-12 && Math.abs(heavens.moon.nn.towards.norm - 1) < 1e-12)
      assert(Math.abs(Math.abs(degreesUp(heavens.sun)) - 23.44) < 0.05)
    }
  }
}
