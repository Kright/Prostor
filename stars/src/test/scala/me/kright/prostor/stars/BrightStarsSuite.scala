package me.kright.prostor.stars

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.sky.Star
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class BrightStarsSuite extends AnyFunSuite {
  private val stars = ArraySeq.from(BrightStars.load().iterator)

  // as books and tables have them; a double star that an eye sees as one is one here
  private val known = ArraySeq[(name: String, hours: Int, minutes: Double, degrees: Double, magnitude: Double)](
    ("Sirius", 6, 45.1, -16.72, -1.46), ("Canopus", 6, 24.0, -52.70, -0.74), ("Rigil Kentaurus", 14, 39.6, -60.83, -0.27),
    ("Arcturus", 14, 15.7, 19.18, -0.05), ("Vega", 18, 36.9, 38.78, 0.03), ("Capella", 5, 16.7, 46.00, 0.08), ("Rigel", 5, 14.5, -8.20, 0.13),
    ("Procyon", 7, 39.3, 5.22, 0.34), ("Achernar", 1, 37.7, -57.24, 0.46), ("Betelgeuse", 5, 55.2, 7.41, 0.5), ("Hadar", 14, 3.8, -60.37, 0.61),
    ("Altair", 19, 50.8, 8.87, 0.76), ("Acrux", 12, 26.6, -63.10, 0.76), ("Aldebaran", 4, 35.9, 16.51, 0.86), ("Antares", 16, 29.4, -26.43, 0.96),
    ("Spica", 13, 25.2, -11.16, 0.97), ("Pollux", 7, 45.3, 28.03, 1.14), ("Fomalhaut", 22, 57.7, -29.62, 1.16), ("Deneb", 20, 41.4, 45.28, 1.25),
    ("Mimosa", 12, 47.7, -59.69, 1.25), ("Regulus", 10, 8.4, 11.97, 1.39), ("Adhara", 6, 58.6, -28.97, 1.50), ("Castor", 7, 34.6, 31.89, 1.58),
    ("Shaula", 17, 33.6, -37.10, 1.62), ("Gacrux", 12, 31.2, -57.11, 1.64), ("Bellatrix", 5, 25.1, 6.35, 1.64), ("Elnath", 5, 26.3, 28.61, 1.65),
    ("Miaplacidus", 9, 13.2, -69.72, 1.69), ("Alnilam", 5, 36.2, -1.20, 1.69), ("Alnair", 22, 8.2, -46.96, 1.74), ("Alnitak", 5, 40.8, -1.94, 1.77),
    ("Alioth", 12, 54.0, 55.96, 1.77), ("Dubhe", 11, 3.7, 61.75, 1.79), ("Mirfak", 3, 24.3, 49.86, 1.80), ("Regor", 8, 9.5, -47.34, 1.83),
    ("Wezen", 7, 8.4, -26.39, 1.84), ("Kaus Australis", 18, 24.2, -34.38, 1.85), ("Avior", 8, 22.5, -59.51, 1.86), ("Alkaid", 13, 47.5, 49.31, 1.86),
    ("Sargas", 17, 37.3, -43.00, 1.87), ("Menkalinan", 5, 59.5, 44.95, 1.90), ("Atria", 16, 48.7, -69.03, 1.92), ("Alhena", 6, 37.7, 16.40, 1.92),
    ("Peacock", 20, 25.6, -56.74, 1.94), ("Alsephina", 8, 44.7, -54.71, 1.96), ("Mirzam", 6, 22.7, -17.96, 1.98), ("Polaris", 2, 31.8, 89.26, 1.98),
    ("Alphard", 9, 27.6, -8.66, 2.00), ("Hamal", 2, 7.2, 23.46, 2.00), ("Diphda", 0, 43.6, -17.99, 2.02), ("Algieba", 10, 20.0, 19.84, 2.08))

  private def towards(star: (name: String, hours: Int, minutes: Double, degrees: Double, magnitude: Double)): Pga3dVector =
    Star.towards(Math.toRadians(15 * (star.hours + star.minutes / 60)), Math.toRadians(star.degrees))

  private def magnitudeOf(light: Iterable[Star]): Double = -2.5 * Math.log10(light.map(_.light.luminance).sum / 2.54e-6)

  private def near(place: Pga3dVector, degrees: Double): ArraySeq[Star] =
    stars.filter(star => (star.towards - place).norm < Math.toRadians(degrees))

  test("the 51 brightest stars of the sky stand in their places, to 0.05 of a degree, and are as bright, to 0.45 of a magnitude, half of them to 0.15") {
    val errors = for (star <- known) yield {
      val found = near(towards(star), degrees = 0.05)
      assert(found.nonEmpty, star.name)
      val error = Math.abs(magnitudeOf(found) - star.magnitude)
      assert(error < 0.45, s"${star.name}: ${magnitudeOf(found)}")
      error
    }
    assert(errors.sorted.apply(errors.size / 2) < 0.15)
  }

  test("nothing else is as bright as they are") {
    for (star <- stars if star.light.luminance > 2.54e-6 * Math.pow(10, -0.4 * 1.95)) {
      assert(known.exists(one => (towards(one) - star.towards).norm < Math.toRadians(0.05)), s"$star, ${magnitudeOf(Seq(star))}")
    }
  }

  test("there are as many as an eye sees: 1500 to the magnitude of 5, 8500 to 6.5, evenly over both halves of the sky; the brightest is the first") {
    def count(magnitude: Double): Int = stars.count(star => magnitudeOf(Seq(star)) < magnitude + 0.005)

    assert(Math.abs(count(5) - 1500) < 60, count(5))
    assert(Math.abs(count(6.5) - 8500) < 150, count(6.5))
    assert(Math.abs(stars.count(_.towards.z > 0).toDouble / stars.size - 0.5) < 0.03)
    for (i <- 1 until stars.size) assert(stars(i).light.luminance <= stars(i - 1).light.luminance * (1 + 1e-9))
  }

  test("Betelgeuse, Antares and Aldebaran are red, Rigel and Spica blue, the sun is between Arcturus and Procyon") {
    def blueness(name: String): Double = {
      val light = near(towards(known.find(_.name == name).get), degrees = 0.05).head.light
      light.b / light.r
    }

    for (red <- Seq("Betelgeuse", "Antares", "Aldebaran"); blue <- Seq("Rigel", "Spica")) assert(blueness(red) < 0.45 && blueness(blue) > 1.4)
    val sun = Star.light(0, 0.65)
    assert(blueness("Arcturus") < sun.b / sun.r && sun.b / sun.r < blueness("Procyon"))
  }
}
