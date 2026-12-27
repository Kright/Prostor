package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import org.scalatest.funsuite.AnyFunSuite

import java.time.Instant
import scala.collection.immutable.ArraySeq

/** Against JPL Horizons, asked on 2026-12-24: quantity 14, the longitude and the latitude of the moon that are in the middle of its disc, and 17, how far
 * its north pole is turned from that of the sky to the east. */
class MoonSuite extends AnyFunSuite {
  private type Row = (moment: String, longitude: Double, latitude: Double, northPole: Double)

  private val places = ArraySeq[(latitude: Double, longitude: Double, rows: ArraySeq[Row])](
    (51.4779, 0.0, ArraySeq(
      ("2024-03-20T06:00:00Z", 4.879131, -5.560091, 13.8799),
      ("2025-06-21T03:00:00Z", -2.476996, -3.196427, 340.6265),
      ("2026-12-23T18:00:00Z", -0.509663, -4.704672, 358.2872),
      ("2030-09-01T22:30:00Z", -2.633344, 5.192755, 22.0292),
      ("2045-01-15T12:00:00Z", 3.222123, 7.027030, 2.2534))),
    (-33.8568, 151.2153, ArraySeq(
      ("2024-03-20T06:00:00Z", 5.593789, -7.168694, 14.2734),
      ("2025-06-21T03:00:00Z", -3.381252, -4.882685, 340.3226),
      ("2026-12-23T18:00:00Z", -1.88933, -6.098903, 357.6752),
      ("2030-09-01T22:30:00Z", -1.81263, 3.537043, 21.7277),
      ("2045-01-15T12:00:00Z", 3.442221, 5.374912, 2.1265))),
    (69.6496, 18.956, ArraySeq(
      ("2024-03-20T06:00:00Z", 5.143432, -5.546099, 13.9608),
      ("2025-06-21T03:00:00Z", -2.824235, -3.163862, 340.5677),
      ("2026-12-23T18:00:00Z", -0.825861, -4.612935, 358.1550),
      ("2030-09-01T22:30:00Z", -2.2918, 5.214054, 21.9749),
      ("2045-01-15T12:00:00Z", 3.263298, 7.011808, 2.2355))),
    (0.0, -78.5, ArraySeq(
      ("2024-03-20T06:00:00Z", 4.214536, -6.425757, 13.7607),
      ("2025-06-21T03:00:00Z", -2.432738, -3.703126, 340.5918),
      ("2026-12-23T18:00:00Z", -0.854324, -4.954973, 358.1373),
      ("2030-09-01T22:30:00Z", -2.784951, 4.752295, 22.0092),
      ("2045-01-15T12:00:00Z", 4.172865, 6.416952, 1.8368))))

  test("the moon is turned and sways as JPL Horizons has it, to 0.3 of a degree") {
    val errors = for (place <- places; row <- place.rows) yield {
      val latitude = Math.toRadians(place.latitude)
      val moon = Almanac(latitude, Math.toRadians(place.longitude)).at(Instant.parse(row.moment)).moon.nn
      val middle = moon.turn.reverse.sandwich(-moon.towards)
      val error = ArraySeq(
        Math.toDegrees(Math.atan2(middle.y, middle.x)) - row.longitude,
        Math.toDegrees(Math.asin(middle.z)) - row.latitude,
        Math.IEEEremainder(MoonSuite.northPole(moon, latitude) - row.northPole, 360)).map(Math.abs).max
      assert(error < 0.3, s"$place, $row")
      error
    }
    info(s"at most ${errors.max} degrees")
  }

  test("a moon by its phase has the middle of its near side to the eye and its north pole to that of the ecliptic") {
    val heavens = Heavens.over(latitude = 0.8, dayOfYear = 100, solarHour = 20)
    for (phase <- 0 until 20) {
      val moon = heavens.withMoon(phase / 20.0).moon.nn
      assert((moon.turn.axisX + moon.towards).norm < 1e-12)
      assert((moon.turn.axisZ - heavens.fromEquator.sandwich(Ecliptic.toEquatorOfJ2000.axisZ)).norm < 2e-3)
    }
  }
}


object MoonSuite {
  /** degrees from the north of the sky to the east, as an eye sees it */
  def northPole(moon: Moon, latitude: Double): Double = {
    val pole = Pga3dVector(0, Math.sin(latitude), -Math.cos(latitude))
    val east = Pga3dVector.crossRightHanded(pole, moon.towards).normalizedByNorm
    val north = Pga3dVector.crossRightHanded(moon.towards, east)
    Math.toDegrees(Math.atan2(moon.turn.axisZ antiDotI east, moon.turn.axisZ antiDotI north))
  }
}
