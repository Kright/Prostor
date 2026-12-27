package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq
import scala.util.Random

final case class Shown(nits: Radiance, scale: Float) derives GpuStruct

class LightSuite extends GlslDeviceSuite {
  private val random = new Random(4)
  private val shown = ArraySeq.fill(10_000) {
    val brightest = Math.pow(10, random.between(-4.0, 9.5))
    Shown(Radiance(brightest * random.nextDouble(), brightest * random.nextDouble(), brightest * random.nextDouble()),
      scale = (Exposure.ofEv100(random.between(-6.0, 16.0)) / 64).toFloat)
  } :+ Shown(Radiance(0, 0, 0), scale = 1)

  private def stored(light: Shown): Pga3dVector = Pga3dVector(light.nits.r, light.nits.g, light.nits.b) * light.scale

  private def largest(v: Pga3dVector): Double = Math.max(v.x, Math.max(v.y, v.z))

  deviceTest("toFrame multiplies by the scale; what is over 32000 keeps its hue and has 32000 in the largest channel, black stays black") {
    val found = answers(shown, "vec4(toFrame(from.nits, from.scale), 0.0)", ViewGlsl.light)
    val clamped = shown.count(light => largest(stored(light)) > 32000)
    assert(clamped > 100 && clamped < shown.size - 100)
    for ((light, answer) <- shown.zip(found)) {
      val exact = stored(light)
      val expected = exact * Math.min(1.0, 32000 / Math.max(largest(exact), 1e-300))
      assert((answer.xyz - expected).norm <= 4e-7 * expected.norm, s"$light")
    }
  }

  deviceTest("fromFrame gives back what toFrame has not clamped") {
    val found = answers(shown, "vec4(fromFrame(toFrame(from.nits, from.scale), from.scale), 0.0)", ViewGlsl.light)
    for ((light, answer) <- shown.zip(found) if largest(stored(light)) < 31999) {
      val nits = Pga3dVector(light.nits.r, light.nits.g, light.nits.b)
      assert((answer.xyz - nits).norm <= 6e-7 * nits.norm, s"$light")
    }
  }

  test("EV100 15, a sunny day, makes 39322 cd/m2 the white of the screen; a step of EV halves the exposure; ev100 is the reverse") {
    assert(Math.abs(1 / Exposure.ofEv100(15) - 39321.6) < 1e-6)
    assert(Exposure.ofEv100(3) == 2 * Exposure.ofEv100(4))
    for (ev <- -20 to 20) assert(Math.abs(Exposure.ev100(Exposure.ofEv100(ev)) - ev) < 1e-12)
  }
}
