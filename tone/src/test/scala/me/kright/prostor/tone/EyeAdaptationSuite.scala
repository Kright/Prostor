package me.kright.prostor.tone

import me.kright.prostor.view.Illuminance
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class EyeAdaptationSuite extends AnyFunSuite {
  private val moonless = 5e-5
  private val byMoon = 0.015
  private val noon = 8000.0

  private def after(seconds: Double, frames: Int, from: Double, to: Double, slowWithin: Double = 0): Double = {
    val eye = new EyeAdaptation
    eye.slowWithin = slowWithin
    eye.nits = from
    for (_ <- 0 until frames) eye.follow(to, seconds / frames)
    eye.nits
  }

  test("a second later an eye is used to the same at 30 and at 240 frames a second, and at uneven ones") {
    for ((from, to) <- Seq((noon, 40.0), (40.0, noon), (byMoon, noon), (100.0, 150.0), (150.0, 100.0)); slowWithin <- Seq(0.0, 2.0, 7.0)) {
      val slow = after(seconds = 1, frames = 30, from, to, slowWithin)
      assert(Math.abs(after(seconds = 1, frames = 240, from, to, slowWithin) / slow - 1) < 1e-12)

      val uneven = new EyeAdaptation
      uneven.slowWithin = slowWithin
      uneven.nits = from
      for (part <- Seq(0.004, 0.1, 0.0, 0.396, 0.5)) uneven.follow(to, part)
      assert(Math.abs(uneven.nits / slow - 1) < 1e-12)
    }
  }

  test("63 % of the way, in stops, is gone in 0.7 s towards light and in 4 s towards the dark") {
    val share = 1 - Math.exp(-1)
    assert(Math.abs(Math.log(after(seconds = 0.7, frames = 7, from = 10, to = 1000) / 10) / Math.log(100) - share) < 1e-12)
    assert(Math.abs(Math.log(1000 / after(seconds = 4, frames = 40, from = 1000, to = 10)) / Math.log(100) - share) < 1e-12)
  }

  test("an eye that is slow near the light it sees is as quick as another till then, follows lanterns that go by half as far, and is used to what stays in half a minute") {
    def stops(a: Double, b: Double): Double = Math.abs(Math.log(a / b) / Math.log(2))

    /** how far it goes there and back past lanterns 2.5 s apart, 1.5 stops over and under their mean */
    def swing(slowWithin: Double): Double = {
      val eye = new EyeAdaptation
      eye.slowWithin = slowWithin
      val used = for (frame <- 0 until 6000) yield {
        eye.follow(0.15 * Math.pow(2, 1.5 * Math.sin(2 * Math.PI * frame / 150)), 1.0 / 60)
        eye.nits
      }
      stops(used.takeRight(150).max, used.takeRight(150).min)
    }

    assert(Math.abs(after(seconds = 1, frames = 60, from = 1, to = 1024, slowWithin = 2) / after(seconds = 1, frames = 60, from = 1, to = 1024) - 1) < 1e-12)
    assert(swing(slowWithin = 2) < 0.6 * swing(slowWithin = 0) && swing(slowWithin = 3) < 0.4 * swing(slowWithin = 0))
    for ((from, to) <- Seq((noon, byMoon), (byMoon, noon), (100.0, 200.0), (200.0, 100.0))) {
      assert(stops(after(seconds = 30, frames = 1800, from, to, slowWithin = 2), to) < 0.2)
    }
    assert(stops(after(seconds = 3, frames = 180, from = 200, to = 100, slowWithin = 2), 100) > 0.6)
  }

  test("the first light is taken at once; what is no light changes nothing") {
    val eye = new EyeAdaptation
    for (nothing <- Seq(0.0, -1.0, Double.NaN, Double.PositiveInfinity)) {
      eye.follow(nothing, seconds = 1)
      assert(eye.nits == 0 && Math.abs(eye.exposure * 1.2 * Math.pow(2, 15) - 1) < 1e-12)
    }
    assert(eye.follow(noon, seconds = 0) == eye.exposure && eye.nits == noon)
    for (nothing <- Seq(0.0, Double.NaN, Double.PositiveInfinity)) assert(eye.follow(nothing, seconds = 1) == eye.exposure && eye.nits == noon)
  }

  test("after a jump the next light and the next colour are taken at once, once, and till then all stays") {
    val eye = new EyeAdaptation
    eye.colorShare = 1
    eye.follow(byMoon, seconds = 1)
    eye.followColor(new LightColor, seconds = 1)
    val before = eye.exposure
    eye.jump()
    assert(eye.follow(0, seconds = 1) == before && eye.follow(noon, seconds = 0.01) != before && eye.nits == noon)
    val evening = LightColor.of(Illuminance(400, 200, 60)).nn
    eye.followColor(null, seconds = 1)
    assert(eye.followColor(evening, seconds = 0.01).shorts == evening.shorts)
    eye.follow(byMoon, seconds = 0.01)
    eye.followColor(new LightColor, seconds = 0.01)
    assert(eye.nits > noon / 2 && eye.white.shorts / evening.shorts > 0.9)
  }

  test("a grey card is shown as 0.18 by any light of day, and the darker the darker under 3 cd/m2; without a fall it is 0.18 at night") {
    val eye = new EyeAdaptation
    val flat = new EyeAdaptation
    flat.nightFall = 0
    def shown(eye: EyeAdaptation, nits: Double): Double = {
      eye.nits = nits
      eye.exposure * nits
    }

    for (nits <- Seq(3.0, 40.0, noon, 1e5)) assert(Math.abs(shown(eye, nits) - 0.18) < 1e-12)
    val falling = Seq(3.0, 0.3, byMoon, 1e-3, moonless).map(shown(eye, _))
    assert(falling.zip(falling.drop(1)).forall(_ > _))
    assert(shown(eye, byMoon) < 0.07 && shown(eye, moonless) < 0.021 && shown(eye, moonless) > 0.019)
    assert(Math.abs(shown(flat, moonless) - 0.18) < 1e-12)
  }

  test("with a rise clouds and snow in the sun are shown brighter than a field, never darker by more light, up to 0.6; without it nothing is another number") {
    val eye = new EyeAdaptation
    val before = ArraySeq(1e-3, 3.0, 4000.0, 9000.0, 5e4).map(eye.toneOf)
    assert(before.drop(1).forall(_ == 0.18))
    eye.dayRise = 0.6
    assert(ArraySeq(1e-3, 3.0, 4000.0).map(eye.toneOf) == before.take(3))
    val rising = ArraySeq.tabulate(200)(i => eye.toneOf(4000 * Math.pow(1.02, i)))
    // so a change of light is still seen as one, and what is brighter is never shown by a brighter exposure
    for ((a, b) <- rising.zip(rising.tail)) assert(b >= a && b < 1.02 * a)
    assert(Math.abs(eye.toneOf(20_000) - 0.18 * Math.pow(5, 0.6)) < 1e-12 && rising.last == 0.6)
    eye.dayTone = 0.8
    assert(eye.toneOf(1e5) == 0.8)
  }

  test("an even view, brighter than a field by the light of its hour, is shown brighter by the rise; one with dark and bright in it is not, and coming out of a cloud the eye lets go slowly") {
    val (inCloud, outside) = (0.3, 2.2)
    def shownOf(spread: Double, rise: Double = 0.6): Double = {
      val eye = new EyeAdaptation
      eye.dayRise = rise
      eye.fieldNits = 1000
      eye.follow(6000, seconds = 1, spread) * 6000
    }
    assert(Math.abs(shownOf(inCloud) - 0.18 * Math.pow(6, 0.6)) < 1e-12)
    assert(Math.abs(shownOf(outside) - 0.18 * Math.pow(1.5, 0.6)) < 1e-12 && shownOf(inCloud, rise = 0) == 0.18)
    val between = ArraySeq.tabulate(200)(i => shownOf(i * 0.01))
    for ((a, b) <- between.zip(between.tail)) assert(b <= a && b > 0.98 * a)

    val eye = new EyeAdaptation
    eye.dayRise = 0.6
    eye.fieldNits = 1000
    val entering = ArraySeq(outside, inCloud, outside).map(spread => ArraySeq.fill(60)(eye.follow(6000, seconds = 1.0 / 60, spread) * 6000))
    assert(entering(1).last > 0.42 && entering(2).last > 0.35)
    assert(entering.flatten.zip(entering.flatten.tail).forall((a, b) => Math.abs(b / a - 1) < 0.03))
  }

  test("speeds and tones change between two frames: the light an eye is used to does not jump, the rest of the way is gone at the new speed") {
    val eye = new EyeAdaptation
    eye.slowWithin = 0
    eye.nits = 10
    eye.follow(1000, seconds = 0.7)
    val before = eye.nits
    eye.toLight = 3
    eye.toDark = 0.5
    assert(eye.nits == before && eye.follow(1000, seconds = 0) == 0.18 / before)

    val share = 1 - Math.exp(-1)
    eye.follow(1000, seconds = 3)
    assert(Math.abs(Math.log(eye.nits / before) / Math.log(1000 / before) - share) < 1e-12)
    eye.nits = 1000
    eye.follow(10, seconds = 0.5)
    assert(Math.abs(Math.log(1000 / eye.nits) / Math.log(100) - share) < 1e-12)

    eye.dayTone = 0.1
    eye.nightFall = 1
    assert(Math.abs(eye.exposure * eye.nits - 0.1) < 1e-12)
    eye.nits = 0.3
    assert(Math.abs(eye.exposure * eye.nits - 0.01) < 1e-12)
  }

  test("a wrong speed or tone is refused by its name and changes nothing") {
    val eye = new EyeAdaptation
    val wrong = ArraySeq[(String, Double => Unit, Seq[Double])](
      ("dayTone", eye.dayTone = _, Seq(0, -0.1, 1.01)),
      ("nightFall", eye.nightFall = _, Seq(-0.1, 1.01)),
      ("dayRise", eye.dayRise = _, Seq(-0.1, 1.01)),
      ("fieldNits", eye.fieldNits = _, Seq(0, -1, 4001)),
      ("toLight", eye.toLight = _, Seq(0, -1)),
      ("toDark", eye.toDark = _, Seq(0, -1)),
      ("slowWithin", eye.slowWithin = _, Seq(-0.1)),
      ("leastNits", eye.leastNits = _, Seq(0, -1)),
      ("toColor", eye.toColor = _, Seq(0, -1)),
      ("colorShare", eye.colorShare = _, Seq(-0.1, 1.01)))
    for ((name, set, values) <- wrong; value <- values :+ Double.NaN :+ Double.PositiveInfinity) {
      val message = intercept[IllegalArgumentException](set(value)).getMessage.nn
      assert(message.contains(name) && message.contains(value.toString))
    }
    assert((eye.dayTone, eye.nightFall, eye.dayRise, eye.toLight, eye.toDark, eye.slowWithin, eye.leastNits, eye.toColor, eye.colorShare) == (0.18, 0.2, 0.0, 0.7, 4.0, 2.0, 1e-5, 10.0, 0.0))
  }

  test("nothing at all is black: under 1e-5 cd/m2 the exposure grows no more") {
    val eye = new EyeAdaptation
    eye.nits = 1e-5
    val most = eye.exposure
    eye.nits = 1e-9
    assert(eye.exposure == most && most < 2000)
  }

  test("an eye that gets used to 1 cd/m2 at least stays there in the dark and comes back to light from there; what is brighter it sees as before") {
    val eye = new EyeAdaptation
    val plain = new EyeAdaptation
    eye.leastNits = 1
    for (_ <- 0 until 100; one <- Seq(eye, plain)) one.follow(moonless, seconds = 1)
    assert(Math.abs(eye.nits - 1) < 1e-12 && eye.exposure == eye.toneOf(1) && plain.nits < 1.1 * moonless)
    assert(eye.follow(100, seconds = 0.7) < plain.follow(100, seconds = 0.7))

    eye.nits = noon
    plain.nits = noon
    for (_ <- 0 until 10) assert(eye.follow(40, seconds = 0.1) == plain.follow(40, seconds = 0.1))
  }

  test("the first colour of light is taken at once, then 63 % of the way in 10 s, the same at 30 and at 240 frames a second; no reading changes nothing") {
    def after(frames: Int): LightColor = {
      val eye = new EyeAdaptation
      eye.followColor(null, seconds = 1)
      eye.followColor(new LightColor(0.2, -1), seconds = 0)
      assert(eye.color.longs == 0.2 && eye.color.shorts == -1)
      for (_ <- 0 until frames) eye.followColor(new LightColor(0, 0.5), seconds = 10.0 / frames)
      eye.followColor(null, seconds = 100)
      eye.color
    }

    val left = Math.exp(-1)
    for (frames <- Seq(1, 300, 2400)) assert(Math.abs(after(frames).longs - 0.2 * left) < 1e-12 && Math.abs(after(frames).shorts - (0.5 - 1.5 * left)) < 1e-12)
  }

  test("a share is seen at once and the colour the eye is used to stays; without a share white is that of the screen") {
    val eye = new EyeAdaptation
    val seen = new LightColor(0.2, -1)
    assert(eye.followColor(seen, seconds = 1).longs == 0 && eye.white.shorts == 0)
    eye.colorShare = 0.5
    assert(eye.white.longs == 0.1 && eye.white.shorts == -0.5 && eye.color.shorts == -1)
    eye.colorShare = 0
    assert(eye.white.longs == 0 && eye.white.shorts == 0)
  }
}
