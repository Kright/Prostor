package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dVector
import org.scalactic.Tolerance
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class LampSuite extends AnyFunSuite, Tolerance {
  test("a lamp whose reach is not told goes to where its brightest direction gives 1 lux") {
    assert(Lamp(Beam.point(100)).reach == 10)
    assert(Lamp(Beam.picture(direction => 400 * direction.z, width = 1, height = 0.5)).reach === 20.0 +- 0.01)
  }

  test("the colour of a hot body is that of its place on the diagram of the CIE: 3000 K at 0.4369, 0.4041, 10000 K at 0.2807, 0.2884") {
    for ((kelvin, r, g, b) <- Seq((3000, 1.770, 0.8445, 0.272), (10_000, 0.872, 0.9948, 1.430))) {
      val color = LampColor.ofKelvin(kelvin)
      assert(color.r === r +- 0.02 && color.g === g +- 0.01 && color.b === b +- 0.02, s"$kelvin K")
    }
  }

  test("the colour of a hot body is known from 1667 to 25000 K and goes without a jump where its curves meet") {
    for (kelvin <- 1667 until 24_900 by 10) {
      val (now, next) = (LampColor.ofKelvin(kelvin), LampColor.ofKelvin(kelvin + 10))
      assert(Math.abs(now.r - next.r) < 0.05 && Math.abs(now.g - next.g) < 0.05 && Math.abs(now.b - next.b) < 0.05, s"at $kelvin K: $now, $next")
    }
    for (kelvin <- Seq(1666.0, 25_001.0, Double.NaN)) intercept[IllegalArgumentException](LampColor.ofKelvin(kelvin))
  }

  test("a colour that is not of a luminance of 1 is refused, and made by `like`") {
    intercept[IllegalArgumentException](LampColor(1, 0, 0))
    intercept[IllegalArgumentException](LampColor.like(0, 0, 0))
    assert(LampColor.like(1, 0, 0) == LampColor.like(20, 0, 0))
  }

  test("lamps that cannot be are refused") {
    val impossible = Seq[() => Any](
      () => Beam.point(-1), () => Beam.point(Double.NaN), () => Beam.point(Double.PositiveInfinity),
      () => Beam.cone(1, inner = 0.5, outer = 0.5), () => Beam.cone(1, inner = -0.1, outer = 1), () => Beam.cone(1, inner = 1, outer = 3.2),
      () => Beam.picture(_ => 1, width = 3.2, height = 1), () => Beam.picture(_ => 1, width = 1, height = 1, columns = 100),
      () => Beam.window(_ => 1, left = 0.3, right = -0.3, bottom = 0.1, top = 0.1), () => Beam.window(_ => 1, left = 1.6, right = 0, bottom = 0.1, top = 0.1),
      () => Beam.picture(_ => -1, width = 1, height = 1), () => Beam.around(_ => 1, side = 64),
      () => Lamp(Beam.point(1), LampColor.white, reach = -1))
    for ((make, i) <- impossible.zipWithIndex) withClue(s"number $i: ")(intercept[IllegalArgumentException](make()))
  }

  test("a beam is dark past its `outer`, which is no wider than a few texels more than the light") {
    def spot(direction: Pga3dVector): Double = if (direction.z > Math.cos(0.4)) 100 else 0

    val around = Beam.around(spot)
    assert(around.outer > 0.4 && around.outer < 0.55)
    assert(Beam.around(_ => 5).outer == Math.PI)
    assert(Beam.around(_ => 0).candela == 0)
    val window = Beam.picture(_ => 1, width = 1.4, height = 0.5)
    val corner = Math.atan(Math.hypot(Math.tan(0.7), Math.tan(0.25)))
    assert(window.outer > corner && window.outer < corner + 0.01)
  }
}
