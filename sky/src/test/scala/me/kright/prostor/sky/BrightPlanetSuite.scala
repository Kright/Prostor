package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.sky.HorizonsSky.{degreesBetween, direction}
import org.scalatest.funsuite.AnyFunSuite

import java.time.Instant
import scala.collection.immutable.ArraySeq

/** Against JPL Horizons, asked on 2026-12-24 for Greenwich: quantities 1, astrometric place of J2000, 4, apparent azimuth and elevation without
 * refraction, and 9, magnitude. */
class BrightPlanetSuite extends AnyFunSuite {
  private type Row = (moment: String, rightAscension: Double, declination: Double, azimuth: Double, elevation: Double, magnitude: Double)

  private val planets = ArraySeq[(planet: BrightPlanet, rows: ArraySeq[Row])](
    (BrightPlanet.Mercury, ArraySeq(
      ("2024-03-20T06:00:00Z", 15.35472, 8.17251, 71.201713, -4.091166, -0.697),
      ("2025-06-21T03:00:00Z", 113.56366, 23.48499, 19.368876, -12.927666, -0.178),
      ("2026-12-23T18:00:00Z", 266.11041, -24.43933, 258.384714, -22.386278, -0.941),
      ("2030-09-01T22:30:00Z", 154.12291, 7.07279, 341.701091, -30.026452, 4.320),
      ("2045-01-15T12:00:00Z", 283.95917, -23.92456, 190.087139, 14.070678, -0.554))),
    (BrightPlanet.Venus, ArraySeq(
      ("2024-03-20T06:00:00Z", 342.01809, -9.02059, 107.991586, 2.748764, -3.878),
      ("2025-06-21T03:00:00Z", 43.35809, 13.76209, 81.921136, 11.339210, -4.220),
      ("2026-12-23T18:00:00Z", 223.65426, -13.28485, 303.199278, -39.300959, -4.656),
      ("2030-09-01T22:30:00Z", 148.89806, 13.83911, 348.617573, -24.169577, -3.906),
      ("2045-01-15T12:00:00Z", 280.84361, -23.13422, 193.119933, 14.449944, -3.906))),
    (BrightPlanet.Mars, ArraySeq(
      ("2024-03-20T06:00:00Z", 330.14228, -13.43056, 120.078179, 5.881205, 1.231),
      ("2025-06-21T03:00:00Z", 154.19028, 11.92008, 338.474611, -24.402106, 1.424),
      ("2026-12-23T18:00:00Z", 160.97618, 11.27373, 22.744381, -24.812804, 0.047),
      ("2030-09-01T22:30:00Z", 133.20931, 18.68090, 5.026393, -19.822790, 1.752),
      ("2045-01-15T12:00:00Z", 322.11218, -16.06657, 152.183498, 18.542215, 1.270))),
    (BrightPlanet.Jupiter, ArraySeq(
      ("2024-03-20T06:00:00Z", 42.37623, 15.39449, 44.740677, -12.194991, -2.099),
      ("2025-06-21T03:00:00Z", 92.40696, 23.27208, 38.051170, -6.753602, -1.893),
      ("2026-12-23T18:00:00Z", 148.99982, 13.53924, 34.019033, -19.093557, -2.353),
      ("2030-09-01T22:30:00Z", 228.48783, -17.16190, 258.818247, -13.255677, -1.943),
      ("2045-01-15T12:00:00Z", 315.78992, -17.49582, 158.743424, 18.780194, -1.978))),
    (BrightPlanet.Saturn, ArraySeq(
      ("2024-03-20T06:00:00Z", 343.94857, -8.61621, 106.223038, 1.924194, 1.033),
      ("2025-06-21T03:00:00Z", 1.94760, -1.54536, 126.219184, 23.568127, 1.002),
      ("2026-12-23T18:00:00Z", 8.05431, 0.76526, 172.108347, 39.175363, 0.704),
      ("2030-09-01T22:30:00Z", 66.76706, 19.72565, 63.452323, 4.479543, 0.042),
      ("2045-01-15T12:00:00Z", 246.45019, -19.86796, 224.943646, 7.047718, 0.541))))

  private val greenwich = Almanac(Math.toRadians(51.4779), 0)

  test("a place at the equator of J2000 is turned to where it stands over the horizon of the date, to 0.015 of a degree: twenty times less than the precession") {
    val errors = for ((_, rows) <- planets; row <- rows) yield {
      val towards = Star.towards(Math.toRadians(row.rightAscension), Math.toRadians(row.declination))
      val error = degreesBetween(greenwich.at(Instant.parse(row.moment)).fromEquator.sandwich(towards), direction(row.azimuth, row.elevation))
      assert(error < 0.015, s"$row")
      error
    }
    info(s"at most ${errors.max} degrees")
  }

  test("planets stand where JPL Horizons has them, to 0.2 of a degree, and are as bright, to 0.15 of a magnitude") {
    for ((planet, rows) <- planets) {
      val errors = for (row <- rows) yield {
        val heavens = greenwich.at(Instant.parse(row.moment))
        val seen = heavens.planets(planet.ordinal)
        val error = degreesBetween(heavens.fromEquator.sandwich(seen.towards), direction(row.azimuth, row.elevation))
        val magnitude = magnitudeOf(seen) - row.magnitude
        assert(error < 0.2, s"$planet, $row")
        assert(Math.abs(magnitude) < 0.15, s"$planet, $row")
        (error, Math.abs(magnitude))
      }
      info(s"$planet: at most ${errors.map(_._1).max} degrees, ${errors.map(_._2).max} magnitudes")
    }
  }

  private def magnitudeOf(star: Star): Double = -2.5 * Math.log10(star.light.luminance / 2.54e-6)
}
