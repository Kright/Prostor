package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.sky.TestSky.towards
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class AirBendSuite extends AnyFunSuite {
  private def minutes(radians: Double): Double = Math.toDegrees(radians) * 60

  private def elevation(direction: Pga3dVector): Double = Math.toDegrees(Math.asin(direction.y))

  test("the air lifts a star at the horizon by 34 minutes, one at 10 degrees by 5.3, one at 45 by 1 and nothing at the zenith") {
    val bend = AirBend(Planet.earth, height = 0)
    for ((seen, expected) <- ArraySeq((0.0, 34.0), (10.0, 5.3), (45.0, 1.0), (90.0, 0.0))) {
      assert(Math.abs(minutes(bend.bend(Math.toRadians(seen))) - expected) < 0.1, s"at $seen degrees")
    }
  }

  test("what stands somewhere is seen where the air bends its ray to, from the ground and from a mountain and from an aeroplane") {
    for (height <- ArraySeq(0.5, 300.0, 3000.0, 11_000.0); standing <- ArraySeq(80.0, 20.0, 3.0, 0.5, 0.0, -0.3); azimuth <- ArraySeq(0.0, 130.0)) {
      val bend = AirBend(Planet.earth, height)
      val seen = bend.seen(towards(azimuth, standing))
      val back = elevation(seen) - Math.toDegrees(bend.bend(Math.toRadians(elevation(seen))))
      assert(Math.abs(back - standing) < 1e-5, s"$standing degrees at $height m")
      assert(Math.abs(Math.atan2(seen.x, seen.z) - Math.atan2(towards(azimuth, standing).x, towards(azimuth, standing).z)) < 1e-9)
    }
  }

  test("from an aeroplane the horizon is bent twice, on the way down to the ground and up again, less what is over the eye") {
    val height = 11_000.0
    val dip = Math.acos(Planet.earth.radius / (Planet.earth.radius + height))
    val bend = minutes(AirBend(Planet.earth, height).bend(-dip))
    assert(bend > 58 && bend < 68, bend)
  }

  test("a body sinks evenly through the horizon, and deep under it the air lifts it no more") {
    for (height <- ArraySeq(0.5, 3000.0)) {
      val bend = AirBend(Planet.earth, height)
      val seen = ArraySeq.tabulate(2000)(i => elevation(bend.seen(towards(0, 5 - i * 0.01))))
      for ((before, after) <- seen.zip(seen.drop(1))) assert(after < before && before - after < 0.02)
      assert(Math.abs(seen.last - (5 - 1999 * 0.01)) < 0.01)
    }
  }

  test("the disc of the sun is by a sixth flatter than wide on the horizon, and round when it stands high") {
    val bend = AirBend(Planet.earth, height = 0)
    assert(Math.abs(bend.flatness(0) - 0.83) < 0.02 && bend.flatness(1.0) > 0.999)
  }

  test("air without refractivity bends nothing") {
    val straight = AirBend(Planet.earth.copy(refractivity = 0), height = 0)
    for (standing <- ArraySeq(30.0, 0.0, -3.0)) assert(straight.seen(towards(70, standing)) == towards(70, standing))
  }
}
