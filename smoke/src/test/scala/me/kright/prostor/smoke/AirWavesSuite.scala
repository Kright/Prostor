package me.kright.prostor.smoke

import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class AirWavesSuite extends AnyFunSuite {
  private val waves = new AirWaves

  private def at(x: Double, y: Double, z: Double, seconds: Double = 3): AirFlow = {
    val flow = new AirFlow
    waves.addTo(flow, x, y, z, seconds, strength = 1)
    flow
  }

  test("the turbulence is neither pressed together nor drawn apart, and its curl is that of its velocities") {
    val random = new Random(1)
    val step = 1e-5
    var greatest = 0.0
    for (_ <- 0 until 1000) {
      val (x, y, z) = (random.between(-100.0, 100.0), random.between(0.0, 5.0), random.between(-100.0, 100.0))
      val alongX = (at(x + step, y, z), at(x - step, y, z))
      val alongY = (at(x, y + step, z), at(x, y - step, z))
      val alongZ = (at(x, y, z + step), at(x, y, z - step))
      def slope(pair: (AirFlow, AirFlow))(part: AirFlow => Double): Double = (part(pair._1) - part(pair._2)) / (2 * step)

      val exact = at(x, y, z)
      assert(Math.abs(slope(alongX)(_.x) + slope(alongY)(_.y) + slope(alongZ)(_.z)) < 1e-6)
      assert(Math.abs(exact.curlX - (slope(alongY)(_.z) - slope(alongZ)(_.y))) < 1e-3)
      assert(Math.abs(exact.curlY - (slope(alongZ)(_.x) - slope(alongX)(_.z))) < 1e-3)
      assert(Math.abs(exact.curlZ - (slope(alongX)(_.y) - slope(alongY)(_.x))) < 1e-3)
      greatest = Math.max(greatest, Math.hypot(exact.x, exact.z))
    }
    assert(greatest > 0.5 && greatest < 3, greatest)
  }

  test("it changes with the time") {
    assert(Math.abs(at(1, 1, 1, seconds = 0).x - at(1, 1, 1, seconds = 1).x) > 0.01)
  }
}
