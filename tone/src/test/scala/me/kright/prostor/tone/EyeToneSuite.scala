package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.prostor.tone.PaintedPictures.{grey, pictureOf, shownOf, stored}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class EyeToneSuite extends VulkanGlslSuite {
  /** each colour as it is shown, 0 to 1
   *
   * @param nitsOfWhite cd/m² */
  private def shown(colors: ArraySeq[Seq[Double]], nitsOfWhite: Double = 8000, hidesBands: Boolean = false, highlightsFrom: Double | Null = null)(using VulkanDevice): ArraySeq[Seq[Double]] =
    withScope { scope =>
      val width = Math.min(colors.size, 1024)
      val filled = colors ++ ArraySeq.fill((width - colors.size % width) % width)(grey(0))
      val picture = pictureOf(scope, width, filled)
      picture.exposure = 1 / nitsOfWhite
      val into = shownOf(scope, picture, VulkanFormat.Rgba32Float)
      val tone = scope(new EyeTone(glsl, hidesBands = hidesBands))
      if (highlightsFrom != null) tone.highlightsFrom = highlightsFrom
      device.queue.run("test/tone")(tone.draw(_, picture, into))
      val texels = PaintedPictures.floatsOf(into.whole)
      colors.indices.to(ArraySeq).map(i => Seq.tabulate(3)(channel => texels(i * 4 + channel).toDouble))
    }

  private val random = new Random(1)
  /** up to 64 times the white, of all hues, saturated ones too */
  private val colors = ArraySeq.fill(2000) {
    val light = Math.pow(2, random.between(-7.0, 6.0))
    Seq.fill(3)(light * Math.pow(random.nextDouble(), 2)).map(stored)
  }

  private def lightOf(encoded: Seq[Double]): Seq[Double] = encoded.map(SrgbCurve.toLinear)
  private def luminanceOf(encoded: Seq[Double]): Double = ReferenceEyeTone.luminance(lightOf(encoded))

  deviceTest("every colour comes out as doubles make it, by day, at dusk and at night") {
    for (nitsOfWhite <- Seq(8000.0, 5.0, 0.3, 0.02, 1e-4)) {
      val off = shown(colors, nitsOfWhite).zip(colors).map((seen, color) =>
        seen.zip(ReferenceEyeTone.shown(color, nitsOfWhite)).map((a, b) => Math.abs(a - b)).max)
      assert(off.max < 0.002, s"white of $nitsOfWhite cd/m2")
    }
  }

  deviceTest("greys of day up to 0.6 are what they are, brighter ones rise and never reach white") {
    val lights = ArraySeq.tabulate(1500)(i => stored(Math.pow(2, i / 100.0 - 7)))
    val greys = shown(lights.map(grey)).map(encoded => SrgbCurve.toLinear(encoded(1)))
    for ((light, seen) <- lights.zip(greys) if light <= 0.6) assert(Math.abs(seen - light) < 2e-4, light)
    assert(greys.zip(greys.drop(1)).forall((darker, brighter) => brighter > darker - 1e-6))
    assert(greys.last > 0.99 && greys.last < 1)
  }

  private val knees = ArraySeq(EyeTone.softest, 0.3, 0.45, 0.6, 0.75, EyeTone.hardest)

  deviceTest("by any knee every colour comes out as doubles make it, 0.6 is the default, and each changes the picture") {
    for (nitsOfWhite <- Seq(8000.0, 0.3)) {
      val byKnee = knees.map { knee =>
        val seen = shown(colors, nitsOfWhite, highlightsFrom = knee)
        for ((color, i) <- colors.zipWithIndex; (a, b) <- seen(i).zip(ReferenceEyeTone.shown(color, nitsOfWhite, knee))) assert(Math.abs(a - b) < 0.002, s"$knee, $color, white of $nitsOfWhite cd/m2")
        seen
      }
      assert(byKnee.distinct.size == knees.size && byKnee(knees.indexOf(0.6)) == shown(colors, nitsOfWhite))
    }
  }

  deviceTest("by any knee greys up to it are what they are, brighter ones rise without a step and stay under white") {
    val lights = ArraySeq.tabulate(4000)(i => stored(Math.pow(2, i / 200.0 - 12)))
    for (knee <- knees) {
      val greys = shown(lights.map(grey), highlightsFrom = knee).map(encoded => SrgbCurve.toLinear(encoded(1)))
      for ((light, seen) <- lights.zip(greys)) assert(Math.abs(seen - ReferenceEyeTone.curve(light, knee)) < 2e-4, s"$knee, $light")
      assert(greys.zip(greys.drop(1)).forall((darker, brighter) => brighter > darker - 1e-5), knee)
      assert(greys.last > 0.99 && greys.last < 1, knee)
    }
  }

  test("the curve has one value and one slope on both sides of any knee, and rises everywhere") {
    val step = 1e-6
    for (i <- 0 to 70) {
      val knee = EyeTone.softest + 0.01 * i

      def curve(light: Double): Double = ReferenceEyeTone.curve(light, knee)
      assert(Math.abs(curve(knee + 1e-12) - curve(knee)) < 1e-11, knee)
      assert(Math.abs((curve(knee) - curve(knee - step)) / step - 1) < 1e-4 && Math.abs((curve(knee + step) - curve(knee)) / step - 1) < 1e-4, knee)
      val rising = ArraySeq.tabulate(2000)(i => curve(0.01 * i))
      assert(rising.zip(rising.drop(1)).forall(_ < _) && rising.last < 1, knee)
    }
  }

  deviceTest("clouds of 11 500 to 25 700 cd/m2 by day from a cabin are less white by 0.3 than by 0.6, and the road under them is the same to the bit") {
    val nits = ArraySeq(2000.0, 11_500.0, 25_700.0)

    def codes(highlightsFrom: Double, nitsOfWhite: Double): ArraySeq[Double] =
      shown(nits.map(it => grey(stored(it / nitsOfWhite))), nitsOfWhite, highlightsFrom = highlightsFrom).map(_(1) * 255)

    for ((brightBias, nitsOfWhite, expected) <- ArraySeq((0, 10_000.0, Seq(235, 247, 216, 236)), (1, 18_000.0, Seq(209, 240, 192, 222)))) {
      val (usual, soft) = (codes(0.6, nitsOfWhite), codes(0.3, nitsOfWhite))
      info(s"brightBias $brightBias, ${knees.map(knee => s"$knee: ${codes(knee, nitsOfWhite).map(_.round).mkString(" ")}").mkString("; ")}")
      assert(usual(0) == soft(0))
      for ((seen, right) <- (usual.drop(1) ++ soft.drop(1)).zip(expected)) assert(Math.abs(seen - right) < 1, s"$usual $soft")
    }
  }

  deviceTest("a knee out of its range is refused by name, and the one before stays") {
    withScope { scope =>
      val tone = scope(new EyeTone(glsl))
      for (wrong <- Seq(0.19, 0.91, Double.NaN)) assert(intercept[IllegalArgumentException](tone.highlightsFrom = wrong).getMessage.nn.contains(s"highlightsFrom is from 0.2 to 0.9, not $wrong"))
      assert(tone.highlightsFrom == 0.6)
    }
  }

  deviceTest("more light is never darker: of any colour, from the light of stars to that of the sun") {
    val steps = 128
    for (hue <- Seq(Seq(1.0, 1.0, 1.0), Seq(1.0, 0.0, 0.0), Seq(0.0, 1.0, 0.0), Seq(0.0, 0.0, 1.0), Seq(1.0, 0.72, 0.3), Seq(1.0, 0.35, 0.05), Seq(0.2, 0.4, 1.0), Seq(0.9, 0.0, 1.0), Seq(0.9, 0.6, 0.0));
         nitsOfWhite <- Seq(8000.0, 30.0, 1.0, 0.03, 1e-3)) {
      val rising = shown(ArraySeq.tabulate(steps)(i => hue.map(_ * Math.pow(2, i / 8.0 - 8))), nitsOfWhite).map(luminanceOf)
      assert(rising.zip(rising.drop(1)).forall((darker, brighter) => brighter > 0.997 * darker), s"$hue, white of $nitsOfWhite cd/m2")
      assert(rising.last > 2 * rising.head)
    }
  }

  deviceTest("gold and a sunset over white keep their hue to 16 degrees and go to white, whereas PlainTone leaves them flat") {
    def chroma(color: Seq[Double]): (chroma: Double, hue: Double) = {
      val lab = ReferenceEyeTone.oklab(color)
      (Math.hypot(lab.y, lab.z), Math.atan2(lab.z, lab.y))
    }

    for (color <- Seq(Seq(1.0, 0.78, 0.34), Seq(1.0, 0.45, 0.12))) {
      val lights = ArraySeq(0.5, 1.5, 4.0, 16.0, 64.0, 400.0)
      val seen = shown(lights.map(light => color.map(it => stored(it * light)))).map(encoded => chroma(lightOf(encoded)))
      assert(seen.forall(it => Math.abs(it.hue - chroma(color).hue) < Math.toRadians(16)), seen)
      val overWhite = seen.drop(1)
      assert(overWhite.zip(overWhite.drop(1)).forall((before, after) => after.chroma < 0.9 * before.chroma), seen)
      assert(seen.last.chroma < 0.25 * chroma(ReferenceTone.shown(color.map(_ * 400)).map(SrgbCurve.toLinear)).chroma, seen)
    }
  }

  deviceTest("a lamp of nearly one primary stays its hue while it brightens, then goes to white: red without yellow, and each step is lighter") {
    for ((lamp, primary) <- Seq(Seq(1.0, 0.0, 0.0) -> 0, Seq(1.0, 0.03, 0.0) -> 0, Seq(1.0, 0.02, 0.03) -> 0, Seq(0.0, 1.0, 0.0) -> 1, Seq(0.03, 1.0, 0.0) -> 1, Seq(0.0, 0.0, 1.0) -> 2, Seq(0.0, 0.03, 1.0) -> 2);
         nitsOfWhite <- Seq(8000.0, 50.0)) {
      val seen = shown(ArraySeq.tabulate(40)(i => lamp.map(light => stored(light * Math.pow(2, i / 4.0)))), nitsOfWhite).map(lightOf)
      for (color <- seen) {
        val others = color.indices.filter(_ != primary).map(color)
        assert(others.max - others.min < 0.13, s"$lamp, white of $nitsOfWhite cd/m2: $color")
      }
      assert(seen(4).sum < 1.25 && seen.last.min > 0.7, s"$lamp, white of $nitsOfWhite cd/m2")
      assert(seen.zip(seen.drop(1)).forall((before, after) => after.min >= before.min - 1e-3 && ReferenceEyeTone.luminance(after) > ReferenceEyeTone.luminance(before)), lamp)
    }
  }

  deviceTest("from a pure lamp to a grey one there is no border at any brightness, and to amber, sky blue or purple a soft one") {
    val steps = 512
    val toGrey = Seq[Double => Seq[Double]](other => Seq(1, other, other), other => Seq(other, 1, other), other => Seq(other, other, 1))
    val toNeighbour = Seq[Double => Seq[Double]](other => Seq(1, other, 0), other => Seq(0, other, 1), other => Seq(1, 0, other))

    def largestStep(gradient: Double => Seq[Double], light: Double): Double = {
      val seen = shown(ArraySeq.tabulate(steps)(i => gradient(Math.pow(i.toDouble / (steps - 1), 2)).map(_ * light)))
      seen.zip(seen.drop(1)).map((a, b) => a.zip(b).map((x, y) => Math.abs(x - y)).max).max
    }

    for (light <- Seq(1.0, 4.0, 16.0, 64.0, 400.0)) {
      assert(toGrey.map(largestStep(_, light)).max < 0.01, light)
      assert(toNeighbour.map(largestStep(_, light)).max < 0.085, light)
    }
  }

  test("a sunset, fire and gold go to white by each channel alone, not as lamps do") {
    for (color <- Seq(Seq(1.0, 0.45, 0.12), Seq(1.0, 0.3, 0.03), Seq(1.0, 0.13, 0.005), Seq(1.0, 0.78, 0.34)); light <- Seq(0.5, 2.0, 8.0, 64.0)) {
      assert(ReferenceEyeTone.nearPrimary(color.map(_ * light)) == color.map(_ * light), color)
    }
  }

  deviceTest("a night has no colours: red and blue of one brightness to the rods are one blue-grey, and red is darker than blue of one luminance") {
    val nitsOfWhite = 1e-4
    val Seq(red, blue) = shown(ArraySeq(Seq(0.4, 0.0, 0.0), Seq(0.0, 0.0, 0.4)), nitsOfWhite).map(lightOf).toSeq: @unchecked
    for (color <- Seq(red, blue)) assert(Math.abs(color(2) / color(0) - 1.75) < 0.02 && color(1) > color(0))
    assert(luminanceOf(shown(ArraySeq(Seq(0.4 / 0.2126 * 0.0722, 0.0, 0.0)), nitsOfWhite).head) < 0.05 * ReferenceEyeTone.luminance(blue))
  }

  deviceTest("the exposure is of the picture alone: a scene drawn with E, 4E and E / 16 differs by that and no more") {
    val nits = ArraySeq.fill(500)(Seq.fill(3)(8000 * 0.03 * random.nextDouble()))
    def lights(exposure: Double): ArraySeq[Seq[Double]] = shown(nits.map(_.map(it => stored(it * exposure))), 1 / exposure).map(lightOf)

    val plain = lights(1.0 / 8000)
    for (factor <- Seq(4.0, 1 / 16.0); (a, b) <- lights(factor / 8000).zip(plain); (seen, expected) <- a.zip(b)) assert(Math.abs(seen / factor - expected) < 2e-4)
  }

  deviceTest("NaN and infinity are magenta, a channel below zero is black") {
    val seen = shown(ArraySeq(Seq(Double.NaN, 0.1, 0.1), Seq(0.1, 0.1, Double.PositiveInfinity), Seq(0.3, -5.0, 0.3), grey(0.2)))
    assert(seen(0) == Seq(1.0, 0.0, 1.0) && seen(1) == Seq(1.0, 0.0, 1.0))
    assert(seen(2)(1) < 1e-3 && seen(2)(0) > 0.5 && seen(3)(1) > 0.4)
  }

  deviceTest("the pattern is half a step of 8 bits at most, 0 in the mean, stands still, and is not there unless asked for") {
    val even = ArraySeq.fill(4096)(grey(stored(0.05)))
    val plain = shown(even)
    val patterned = shown(even, hidesBands = true)
    val steps = patterned.zip(plain).map((a, b) => (a(1) - b(1)) * 255)
    assert(plain.distinct.size == 1)
    assert(steps.min >= -0.501 && steps.max <= 0.501 && steps.max - steps.min > 0.95 && Math.abs(steps.sum / steps.size) < 0.01)
    assert(patterned == shown(even, hidesBands = true))
  }

  deviceTest("each eye goes into its own layer, displays side by side each into an image of its own") {
    withScope { scope =>
      val tone = scope(new EyeTone(glsl))
      val eyes = pictureOf(scope, 1, ArraySeq(grey(0.2)), ArraySeq(grey(0.5)))
      eyes.exposure = 1e-4
      val ofEyes = shownOf(scope, eyes)
      val wide = pictureOf(scope, 4, ArraySeq(grey(0.1), grey(0.2), grey(0.3), grey(0.4)))
      wide.exposure = 1e-4
      val part = scope(new VulkanImage(VulkanImageInfo("test/part", VulkanFormat.Rgba8, 2, 1, target = true)))
      device.queue.run("test/parts") { list =>
        tone.draw(list, eyes, ofEyes)
        tone.drawPart(list, wide, part, x = 2, y = 0)
      }
      def isGrey(rgba: Seq[Int], light: Double): Boolean = ReferenceTone.isNear(rgba, grey(light))

      assert(isGrey(VulkanTestPixels.of(ofEyes.view(layers = 0 to 0)).rgba(0, 0), 0.2))
      assert(isGrey(VulkanTestPixels.of(ofEyes.view(layers = 1 to 1)).rgba(0, 0), 0.5))
      assert(isGrey(VulkanTestPixels.of(part.whole).rgba(0, 0), 0.3) && isGrey(VulkanTestPixels.of(part.whole).rgba(1, 0), 0.4))
    }
  }
}
