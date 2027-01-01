package me.kright.prostor.scenery

import me.kright.prostor.region.{GeoFrame, GeoPoint, GroundPoint}
import me.kright.prostor.sky.Heavens
import org.scalatest.funsuite.AnyFunSuite

class CitySunSuite extends AnyFunSuite {
  private val prague = GeoPoint.ofDegrees(50.0870, 14.4110)
  private val frame = new GeoFrame(prague)

  private def sunAt(hour: Double): GroundPoint = {
    val towards = Heavens.over(prague.latitude, dayOfYear = 80, solarHour = hour).sun
    GroundPoint(towards.x, towards.z) * (1 / Math.hypot(towards.x, towards.z))
  }

  private def wayTo(latitude: Double, longitude: Double): GroundPoint = {
    val to = frame.toGround(GeoPoint.ofDegrees(latitude, longitude))
    to * (1 / to.length)
  }

  test("the sun at noon stands over what lies to the south on the map, and at six in the morning of the equinox over the east") {
    assert((sunAt(12) - wayTo(49.9, 14.4110)).length < 0.02)
    assert((sunAt(6) - wayTo(50.0870, 14.6)).length < 0.05)
  }
}
