package me.kright.prostor.examples.city

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.nature.Land
import me.kright.prostor.region.GroundPoint
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class CityTourSuite extends AnyFunSuite {
  private val level = Land((_, _) => 0)

  test("it flies over high houses and not through them, and climbs no steeper than a lift") {
    val tops = ArraySeq(Pga3dPoint(0, 380, 500), Pga3dPoint(-600, 250, 0))
    val tour = new CityTour(GroundPoint(0, 0), radius = 520, tops)
    val eyes = Iterator.iterate(tour.at(level))(eye => tour.next(eye, level, dt = 0.1)).take(6000).toVector
    for (eye <- eyes; top <- tops if Math.hypot(eye.place.x - top.x, eye.place.z - top.z) < 100) assert(eye.place.y > top.y + 30)
    assert(eyes.zip(eyes.tail).forall((a, b) => Math.abs(b.place.y - a.place.y) < 1))
    assert(eyes.exists(_.place.y < 200))
  }
}
