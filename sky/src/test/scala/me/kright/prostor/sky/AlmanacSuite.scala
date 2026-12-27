package me.kright.prostor.sky

import me.kright.prostor.sky.HorizonsSky.{degreesBetween, direction}
import org.scalatest.funsuite.AnyFunSuite

import java.time.Instant
import scala.collection.immutable.ArraySeq

/** Against JPL Horizons, asked on 2026-12-23: quantity 4, apparent azimuth and elevation without refraction, and 10, the lit share of the
 * moon, for places at the level of the sea. */
class AlmanacSuite extends AnyFunSuite {
  private type Row = (moment: String, sunAzimuth: Double, sunElevation: Double, moonAzimuth: Double, moonElevation: Double, moonLit: Double)

  private val places = ArraySeq[(latitude: Double, longitude: Double, rows: ArraySeq[Row])](
    (51.4779, 0.0, ArraySeq(
      ("2024-03-20T06:00:00Z", 88.526043, -1.114515, 323.077086, -7.621882, 0.7869660),
      ("2025-06-21T03:00:00Z", 40.293764, -5.510093, 94.060107, 21.119508, 0.2437447),
      ("2026-12-23T18:00:00Z", 255.049342, -18.245699, 75.636546, 23.365444, 0.9979887),
      ("2030-09-01T22:30:00Z", 334.756180, -27.464404, 277.514590, -25.707272, 0.1844448),
      ("2045-01-15T12:00:00Z", 177.676131, 17.496606, 205.613356, 5.488999, 0.0665787))),
    (-33.8568, 151.2153, ArraySeq(
      ("2024-03-20T06:00:00Z", 288.298213, 24.999209, 59.080866, 1.504369, 0.7912164),
      ("2025-06-21T03:00:00Z", 343.127698, 30.770262, 288.585476, 0.221901, 0.2506742),
      ("2026-12-23T18:00:00Z", 125.495847, -8.227392, 305.641599, 1.119261, 0.9961698),
      ("2030-09-01T22:30:00Z", 59.177509, 25.927075, 106.264295, 1.304298, 0.1897040),
      ("2045-01-15T12:00:00Z", 213.043798, -27.639429, 179.639483, -28.824614, 0.0645256))),
    (69.6496, 18.9560, ArraySeq(
      ("2024-03-20T06:00:00Z", 106.083382, 5.915099, 340.125723, 3.802270, 0.7888455),
      ("2025-06-21T03:00:00Z", 57.557890, 13.331897, 119.734495, 24.899045, 0.2463467),
      ("2026-12-23T18:00:00Z", 279.441277, -28.521126, 102.434085, 33.186471, 0.9978488),
      ("2030-09-01T22:30:00Z", 356.442824, -12.321539, 304.178662, -28.048821, 0.1867567),
      ("2045-01-15T12:00:00Z", 195.457914, -1.419031, 222.516382, -14.573177, 0.0663920))),
    (0.0, -78.5, ArraySeq(
      ("2024-03-20T06:00:00Z", 89.715370, -80.346032, 296.757653, 25.685750, 0.7818406),
      ("2025-06-21T03:00:00Z", 307.826393, -49.566082, 61.406718, -58.635184, 0.2434346),
      ("2026-12-23T18:00:00Z", 205.092067, 63.962014, 28.752946, -58.671192, 0.9976451),
      ("2030-09-01T22:30:00Z", 278.140045, 10.855517, 244.198666, 53.622491, 0.1833148),
      ("2045-01-15T12:00:00Z", 111.238402, 8.513073, 125.142300, 34.322801, 0.0621403))))

  test("the sun and the moon stand where JPL Horizons has them, to 0.02 and 0.4 of a degree, from the pole to the equator") {
    val errors = for (place <- places; row <- place.rows) yield {
      val almanac = Almanac(Math.toRadians(place.latitude), Math.toRadians(place.longitude))
      val moment = Instant.parse(row.moment)
      val ofSun = degreesBetween(almanac.at(moment).sun, direction(row.sunAzimuth, row.sunElevation))
      val ofMoon = degreesBetween(almanac.at(moment).moon.nn.towards, direction(row.moonAzimuth, row.moonElevation))
      assert(ofSun < 0.02, s"$place, $row")
      assert(ofMoon < 0.4, s"$place, $row")
      (ofSun, ofMoon)
    }
    info(s"at most ${errors.map(_._1).max} and ${errors.map(_._2).max} degrees")
  }

  test("the phase of the moon follows from the two directions, to 0.01 of its disc") {
    for (place <- places; row <- place.rows) {
      val almanac = Almanac(Math.toRadians(place.latitude), Math.toRadians(place.longitude))
      val moment = Instant.parse(row.moment)
      val lit = (1 - (almanac.at(moment).sun antiDotI almanac.at(moment).moon.nn.towards)) / 2
      assert(Math.abs(lit - row.moonLit) < 0.01, s"$place, $row: $lit")
    }
  }

  test("a place over the pole is refused") {
    assert(intercept[IllegalArgumentException](Almanac(51.4779, 0)).getMessage.nn.contains("radians is over the pole"))
  }
}
