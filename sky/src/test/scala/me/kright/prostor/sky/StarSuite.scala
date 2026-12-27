package me.kright.prostor.sky

import org.scalatest.funsuite.AnyFunSuite

class StarSuite extends AnyFunSuite {
  test("the sun as a star of its magnitude and colour is the sun of the planet, to 10 % in all three primaries") {
    val sun = Star.light(magnitude = -26.74, colorIndex = 0.65)
    val known = Planet.earth.sunlight
    for ((found, light) <- Seq((sun.r, known.r), (sun.g, known.g), (sun.b, known.b))) assert(Math.abs(found / light - 1) < 0.1, s"$sun, $known")
  }

  test("five magnitudes are a hundred times, whatever the colour") {
    for (colour <- Seq(-0.4, 0.0, 0.65, 1.8, 5.0)) {
      val bright = Star.of(1, 0.5, magnitude = 1, colour)
      val faint = Star.of(1, 0.5, magnitude = 6, colour)
      assert(Math.abs(bright.light.luminance / faint.light.luminance - 100) < 1e-9)
      assert(Math.abs(bright.light.luminance - 1.0112e-6) < 1e-10)
    }
  }

  test("redder by B - V is redder in the picture, without a step") {
    val shares = for (i <- 0 to 600) yield {
      val light = Star.light(0, -0.6 + 0.01 * i)
      light.b / light.r
    }
    for ((bluer, redder) <- shares.zip(shares.tail)) assert(redder <= bluer && redder > bluer - 0.06)
    assert(shares.head > 1.8 && shares.last < 0.01)
  }
}
