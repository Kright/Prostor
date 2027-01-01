package me.kright.prostor.region

import org.scalatest.funsuite.AnyFunSuite

class GeoFrameSuite extends AnyFunSuite {
  private val prague = GeoPoint.ofDegrees(50.0870, 14.4110)
  private val frame = new GeoFrame(prague)

  test("x goes to the east and z to the south, by the lengths of a degree on WGS 84") {
    val north = frame.toGround(GeoPoint.ofDegrees(50.0970, 14.4110))
    val east = frame.toGround(GeoPoint.ofDegrees(50.0870, 14.4210))

    // 111 229.0 m a degree of latitude there, 71 550.8 m one of longitude
    assert(Math.abs(north.z + 1112.29) < 0.05 && Math.abs(north.x) < 1e-6)
    assert(Math.abs(east.x - 715.6) < 0.5 && Math.abs(east.z) < 0.1)
  }

  test("a place goes to the ground and back to a tenth of a millimetre 30 km around") {
    for (x <- -30_000 to 30_000 by 7500; z <- -30_000 to 30_000 by 7500) {
      val back = frame.toGround(frame.toEarth(GroundPoint(x, z)))
      assert((back - GroundPoint(x, z)).length < 1e-4)
    }
  }

  test("10 km from the middle a length is wrong by a few millimetres a kilometre") {
    val far = frame.toEarth(GroundPoint(10_000, 0))
    val there = new GeoFrame(far)
    val aside = there.toEarth(GroundPoint(1000, 0))
    val seen = (frame.toGround(aside) - frame.toGround(far)).length

    assert(Math.abs(seen - 1000) < 0.002)
  }

  test("a compass goes from the north by the east") {
    assert((GroundPoint.ofCompass(0) - GroundPoint(0, -1)).length < 1e-12)
    assert((GroundPoint.ofCompass(Math.PI / 2) - GroundPoint(1, 0)).length < 1e-12)
    assert(GroundPoint(0, -1).right == GroundPoint(1, 0))
  }

  test("a place on the 180th meridian has a box on each side of it") {
    val frame = new GeoFrame(GeoPoint.ofDegrees(-16.8, 180))
    val boxes = frame.boxesAround(-1000, -1000, 2000, 1000)
    val (west, east) = (boxes(0), boxes(1))
    assert(boxes.length == 2 && Math.abs(west.east - Math.PI) < 1e-12 && Math.abs(east.west + Math.PI) < 1e-12)
    assert(Math.abs(frame.toGround(GeoPoint(west.south, west.west)).x + 1000) < 1 && Math.abs(frame.toGround(GeoPoint(east.south, east.east)).x - 2000) < 1)
  }
}
