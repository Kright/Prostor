package me.kright.prostor.smoke

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.glsl.{GlslReplacement, ReplacingCompiler}
import me.kright.prostor.view.EnvironmentGlsl
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq

class SmokeNoiseSuite extends VulkanGlslSuite {
  private val side = SmokeNumbers.noiseSide

  /** @param values by x, y, z; the slopes a period */
  private final class Read(val values: ArraySeq[Double], val slopes: ArraySeq[Pga3dVector]) {
    def value(x: Int, y: Int, z: Int): Double = values(index(x, y, z))

    def index(x: Int, y: Int, z: Int): Int = Math.floorMod(x, side) + side * (Math.floorMod(y, side) + side * Math.floorMod(z, side))
  }

  private def read(noise: SmokeNoise)(using VulkanDevice): Read = withScope { scope =>
    val count = side * side * side
    val readback = scope(new VulkanReadback("test/noise", 4L * count))
    device.queue.run("test") { list =>
      noise.prepare(list)
      list.read(noise.image.whole, readback)
    }
    val bytes = readback.await()
    def share(i: Int): Double = (bytes.get(ValueLayout.JAVA_BYTE, i) & 255) / 255.0
    def slope(i: Int): Double = 16 * (share(i) - 0.5)
    new Read(ArraySeq.tabulate(count)(i => share(4 * i + 3)), ArraySeq.tabulate(count)(i => Pga3dVector(slope(4 * i), slope(4 * i + 1), slope(4 * i + 2))))
  }

  private def made(compiler: ShaderCompiler)(using VulkanDevice): Read = withScope(scope => read(scope(new SmokeNoise(scope(new SmokePrograms(compiler, TestSmoke.black.glsl, EnvironmentGlsl.noLamps)).noise))))

  private def constant(name: String): Double = s"$name = ([0-9.]+);".r.findFirstMatchIn(SmokeGlsl.noise.text).get.group(1).nn.toDouble

  deviceTest("its mean and its spread are the constants of its text") {
    val values = made(glsl).values
    val mean = values.sum / values.size
    val spread = Math.sqrt(values.map(value => (value - mean) * (value - mean)).sum / values.size)
    info(s"the mean is $mean, the spread $spread")
    assert(Math.abs(mean - constant("smokeNoiseMean")) < 0.002 && Math.abs(spread - constant("smokeNoiseSpread")) < 0.002)
  }

  deviceTest("it repeats without a seam in each direction, and its slope is that of its values") {
    val noise = made(glsl)
    val directions = ArraySeq((1, 0, 0), (0, 1, 0), (0, 0, 1))
    for (((dx, dy, dz), direction) <- directions.zipWithIndex) {
      def step(x: Int, y: Int, z: Int): Double = noise.value(x + dx, y + dy, z + dz) - noise.value(x, y, z)

      def rootMeanSquare(slice: Int): Double = {
        val steps = for (a <- 0 until side; b <- 0 until side) yield direction match {
          case 0 => step(slice, a, b)
          case 1 => step(a, slice, b)
          case _ => step(a, b, slice)
        }
        Math.sqrt(steps.map(step => step * step).sum / steps.size)
      }
      val inside = (0 until side - 1).map(rootMeanSquare)
      assert(rootMeanSquare(side - 1) < inside.max && rootMeanSquare(side - 1) > inside.min)
    }

    var clamped = 0
    for (x <- 0 until side; y <- 0 until side; z <- 0 until side) {
      val slope = noise.slopes(noise.index(x, y, z))
      val expected = Pga3dVector(noise.value(x + 1, y, z) - noise.value(x - 1, y, z), noise.value(x, y + 1, z) - noise.value(x, y - 1, z),
        noise.value(x, y, z + 1) - noise.value(x, y, z - 1)) * (side / 2.0)
      for ((found, exact) <- Seq((slope.x, expected.x), (slope.y, expected.y), (slope.z, expected.z))) {
        if (Math.abs(exact) > 7.9) clamped += 1
        else assert(Math.abs(found - exact) < 0.2)
      }
    }
    assert(clamped < 0.001 * side * side * side)
  }

  deviceTest("it is made once, again after a list that was given up, and again when a program puts another text in place of it") {
    val compiler = new ReplacingCompiler(glsl, ArraySeq.empty)
    withScope { scope =>
      val noise = scope(new SmokeNoise(scope(new SmokePrograms(compiler, TestSmoke.black.glsl, EnvironmentGlsl.noLamps)).noise))
      intercept[ArithmeticException](device.queue.run("broken") { list =>
        noise.prepare(list)
        throw new ArithmeticException
      })
      noise.forget()
      val before = read(noise).values
      assert(before.max > 0.9)
      assert(read(noise).values.sameElements(before))

      val even = new GlslReplacement("smoke_noise", "const float smokeNoiseMean = 0.5;\nconst float smokeNoiseSpread = 1.0;\nfloat smokeNoise(vec3 at) { return 0.5; }")
      scope(compiler.change(ArraySeq(even))).take()
      assert(read(noise).values.forall(value => Math.abs(value - 0.5) < 0.01))
    }
  }
}
