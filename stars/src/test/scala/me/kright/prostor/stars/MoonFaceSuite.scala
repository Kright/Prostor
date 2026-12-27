package me.kright.prostor.stars

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.sky.Star
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class MoonFaceSuite extends AnyFunSuite {
  private val map = MoonFace.load()

  private def at(latitude: Double, longitude: Double): Double = map.at(Star.towards(Math.toRadians(longitude), Math.toRadians(latitude)))

  test("the seas are dark, the highlands and the young craters bright, each in its place") {
    val dark = ArraySeq[(name: String, latitude: Double, longitude: Double)](("Sea of Crises", 17, 59), ("Sea of Serenity", 28, 17), ("Sea of Tranquillity", 8, 31),
      ("Sea of Moisture", -24, -39), ("Sea of Fecundity", -4, 51), ("Plato", 51.6, -9.4), ("Grimaldi", -5.5, -68.3))
    val bright = ArraySeq[(name: String, latitude: Double, longitude: Double)](("Tycho", -43.3, -11.4), ("Aristarchus", 23.7, -47.5), ("Copernicus", 9.6, -20.1),
      ("Proclus", 16.1, 46.9), ("Stevinus A", -31.8, 51.6), ("southern highlands", -30, 15), ("Anaxagoras", 73.5, -10.1))
    for (place <- dark) assert(at(place.latitude, place.longitude) < 0.78, place.name)
    for (place <- bright) assert(at(place.latitude, place.longitude) > 1.1, place.name)
  }

  test("the light of a full moon is that without a map: the mean of its disc is 1, and stays so to 3 % as it sways") {
    assert(Math.abs(meanOfDisc(longitude = 0, latitude = 0) - 1) < 0.002)
    for (longitude <- ArraySeq(-9, 0, 9); latitude <- ArraySeq(-8, 0, 8)) assert(Math.abs(meanOfDisc(longitude, latitude) - 1) < 0.03, s"$longitude, $latitude")
  }

  test("there is no step at 60 degrees, where the sheets of the poles are joined") {
    for (sign <- ArraySeq(-1, 1)) {
      val steps = for (longitude <- -90 to 90) yield at(sign * 60.25, longitude) / at(sign * 59.75, longitude)
      assert(Math.abs(steps.sum / steps.length - 1) < 0.03, s"$sign: ${steps.sum / steps.length}")
    }
  }

  private def meanOfDisc(longitude: Double, latitude: Double): Double = {
    val toEye = Star.towards(Math.toRadians(longitude), Math.toRadians(latitude))
    val east = Pga3dVector.crossRightHanded(Pga3dVector(0, 0, 1), toEye).normalizedByNorm
    val north = Pga3dVector.crossRightHanded(toEye, east)
    val side = 400
    val seen = for (row <- 0 until side; column <- 0 until side; x = (column + 0.5) * 2 / side - 1; y = 1 - (row + 0.5) * 2 / side; if x * x + y * y < 1)
      yield map.at(east * x + north * y + toEye * Math.sqrt(1 - x * x - y * y))
    seen.sum / seen.length
  }
}
