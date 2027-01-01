package me.kright.prostor.examples.city

import me.kright.gametools.pga3d.Pga3dPoint
import org.scalatest.funsuite.AnyFunSuite

class CityEyeSuite extends AnyFunSuite {
  test("an eye looks at what it is told to look at") {
    val (from, to) = (Pga3dPoint(100, 50, -30), Pga3dPoint(-20, 10, 80))
    val eye = CityEye.looking(from, to)
    assert((eye.forward - (to - from).normalizedByNorm).norm < 1e-9)
    assert(Math.abs(eye.right.y) < 1e-12)
  }

  test("it glides from one eye to another, turns the short way round and ends exactly there") {
    val (from, to) = (CityEye(Pga3dPoint(0, 10, 0), 3.0, 0), CityEye(Pga3dPoint(500, 90, 0), -3.0, -1))
    val glide = new CityGlide(from, to)
    val eyes = Iterator.continually(glide.next(1 / 60.0)).takeWhile(_ => !glide.isOver).toVector
    assert(eyes.length > 60 && eyes.length < 240)
    assert(eyes.forall(eye => Math.abs(Math.IEEEremainder(eye.yaw - Math.PI, 2 * Math.PI)) < 0.15))
    assert(eyes.zip(eyes.tail).forall((a, b) => (b.place - a.place).norm < 12))
    assert(glide.next(1) == to)
  }
}
