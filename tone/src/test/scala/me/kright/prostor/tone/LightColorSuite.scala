package me.kright.prostor.tone

import me.kright.prostor.view.Illuminance
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class LightColorSuite extends AnyFunSuite {
  private val lowSun = Illuminance(18756, 6614, 855)
  private val blueHour = Illuminance(19, 22, 48)
  private val lights = ArraySeq(lowSun, blueHour, Illuminance(114375, 92679, 73145), Illuminance(300, 150, 20), Illuminance(1, 9, 2))

  private def colorOf(light: Illuminance): LightColor = LightColor.of(light).nn

  private def shown(white: LightColor, light: Illuminance): Seq[Double] = {
    def times(rows: Array[Double], x: Double, y: Double, z: Double): Seq[Double] = Seq.tabulate(3)(i => rows(3 * i) * x + rows(3 * i + 1) * y + rows(3 * i + 2) * z)

    val Seq(long, medium, short) = times(LightColor.cones, light.r, light.g, light.b): @unchecked
    times(LightColor.colors, white.gainOfLongs * long, white.gainOfMediums * medium, white.gainOfShorts * short)
  }

  private def luminance(light: Illuminance): Double = ReferenceEyeTone.luminance(Seq(light.r, light.g, light.b))

  test("what is white in a light becomes white and stays as bright") {
    for (light <- lights; channel <- shown(colorOf(light), light)) assert(Math.abs(channel / luminance(light) - 1) < 1e-3, light)
  }

  test("a share of the colour of a light takes so much of it away, and the brightness of a white card in it stays to 0.3 %") {
    for (light <- lights.take(4); share <- Seq(0.25, 0.5, 0.75)) {
      val whole = colorOf(light)
      val seen = shown(new LightColor(share * whole.longs, share * whole.shorts), light)
      val left = colorOf(Illuminance(seen(0), seen(1), seen(2)))
      assert(Math.abs(left.longs - (1 - share) * whole.longs) < 1e-4 && Math.abs(left.shorts - (1 - share) * whole.shorts) < 1e-4)
      assert(Math.abs(ReferenceEyeTone.luminance(seen) / luminance(light) - 1) < 0.003)
    }
  }

  test("the white of a screen is 0 and 0, and to be used to it changes nothing") {
    val white = colorOf(Illuminance(500, 500, 500))
    assert(Math.abs(white.longs) < 1e-6 && Math.abs(white.shorts) < 1e-6)
    assert(new LightColor().isWhite && shown(new LightColor, lowSun).zip(Seq(lowSun.r, lowSun.g, lowSun.b)).forall((a, b) => Math.abs(a / b - 1) < 1e-5))
  }

  test("what gives no light has no colour and leaves the one before") {
    val dark = Illuminance(0, 0, 0)
    val color = colorOf(lowSun)
    val before = (color.longs, color.shorts)
    color.set(dark)
    assert(LightColor.of(dark) == null && (color.longs, color.shorts) == before)
  }
}
