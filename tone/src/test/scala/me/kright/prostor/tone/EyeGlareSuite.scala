package me.kright.prostor.tone

import org.scalatest.funsuite.AnyFunSuite

class EyeGlareSuite extends AnyFunSuite {
  test("from 1 to 30 degrees the veil is near that of Stiles and Holladay, 10 / angle^2, for a young eye and more for an old one") {
    for (degrees <- 1 to 30) {
      val veil = EyeGlare().perLux(Math.toRadians(degrees)) * degrees * degrees
      assert(veil > 6 && veil < 20, s"at $degrees")
      assert(EyeGlare(age = 70).perLux(Math.toRadians(degrees)) * degrees * degrees > 1.3 * veil, s"at $degrees")
    }
  }

  test("an age and a pigmentation that no eye has are refused") {
    assert(intercept[IllegalArgumentException](EyeGlare(age = 121)).getMessage.nn.contains("an eye of 121.0 years, and it is from 0 to 120.0"))
    assert(intercept[IllegalArgumentException](EyeGlare(pigmentation = Double.NaN)).getMessage.nn.contains("an eye of the pigmentation NaN, and it is from 0 to 1.2"))
    for (age <- Seq(0.0, 120.0); angle <- Seq(0.0, 0.01, 1.5)) assert(EyeGlare(age, pigmentation = 1.2).perLux(angle) > 0)
  }

  test("the shares are the integral of the function: of all angles about 1, more with each angle") {
    for (eye <- Seq(EyeGlare(), EyeGlare(age = 70), EyeGlare(pigmentation = 0), EyeGlare(pigmentation = 1.2))) {
      val all = eye.shareWithin(Math.PI / 2)
      assert(all > 0.93 && all < 1.15, s"$eye: $all")

      val steps = 200_000
      val (from, to) = (Math.toRadians(0.5), Math.toRadians(20))
      val sum = (0 until steps).map { i =>
        val angle = from + (to - from) * (i + 0.5) / steps
        eye.perLux(angle) * 2 * Math.PI * Math.sin(angle) * (to - from) / steps
      }.sum
      assert(Math.abs((eye.shareWithin(to) - eye.shareWithin(from)) / sum - 1) < 1e-3, s"$eye")

      val shares = (-20 to 0).map(power => eye.shareWithin(Math.exp(power * 0.7)))
      assert(shares.zip(shares.drop(1)).forall(_ <= _) && shares.head < 1e-3)
    }
  }
}
