package me.kright.prostor.sky

import org.scalactic.Tolerance
import me.kright.prostor.view.GlslDeviceSuite
import me.kright.prostor.sky.StarTwinkleSuite.*
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad, UInt}

import scala.collection.immutable.ArraySeq

class StarTwinkleSuite extends GlslDeviceSuite, Tolerance {
  /** @param elevations degrees */
  private def swings(height: Double, elevations: ArraySeq[Double], planet: Planet = Planet.earth)(using VulkanDevice): ArraySeq[Double] = {
    answers(elevations.map(e => TwinkleWay(AirBend(planet, height), Math.sin(Math.toRadians(e)).toFloat)), "vec4(twinkleSwing(from.air, from.air.height, from.sine))", SkyGlsl.starTwinkle)
      .map(_.x.toDouble)
  }

  /** each star at each moment, seconds */
  private def lights(swing: Double, stars: Range, moments: ArraySeq[Double], parted: Double = 0)(using VulkanDevice): ArraySeq[ArraySeq[Light]] = {
    val asked = for (star <- ArraySeq.from(stars); at <- moments) yield TwinkleMoment(swing.toFloat, parted.toFloat, star, StarPoints.twinkleTime(at))
    val found = answers(asked, "vec4(starTwinkle(from.swing, from.parted, from.star, from.time), 0.0)", SkyGlsl.starTwinkle)
    found.map(a => (r = a.x.toDouble, g = a.y.toDouble, b = a.z.toDouble)).grouped(moments.size).to(ArraySeq)
  }

  deviceTest("a display shows a star on the ground swing by 12 % overhead, 23 % at 30 degrees and 37 % at 10, and no air, no twinkling") {
    val found = swings(height = 1.7, ArraySeq(90.0, 30.0, 10.0))
    for ((swing, expected) <- found.zip(ArraySeq(0.122, 0.235, 0.368))) assert(swing === expected +- 0.05 * expected, found)
    assert(swings(height = 1.7, ArraySeq(90.0, 10.0, 0.0), TestSky.straight).forall(_ == 0))
  }

  deviceTest("the swing changes evenly from the horizon to overhead, under the level of the eye too, and is less from higher up; over the air only the rim of the Earth makes it") {
    val step = 0.02
    val heights = ArraySeq(0.0, 3000.0, 10_000.0, 20_000.0, 99_000.0)
    val found = heights.map { height =>
      val dip = Math.toDegrees(Math.acos(Planet.earth.radius / (Planet.earth.radius + height)))
      val elevations = ArraySeq.tabulate(((90 + dip) / step).toInt)(i => 90 - i * step)
      val seen = swings(height, elevations)
      assert(seen.forall(swing => swing >= 0 && swing < 0.4), s"$height m")
      for (((a, b), at) <- seen.zip(seen.drop(1)).zip(elevations)) assert(b >= a - 1e-4 && b - a < 0.02, s"$height m, $at degrees: $a, $b")
      seen
    }
    for ((low, high) <- found.zip(found.drop(1)); (a, b) <- low.zip(high)) assert(b <= a + 1e-4)
    assert(found.last.take((90 / step).toInt).forall(_ < 1e-3) && found.last.last > 0.3)
  }

  deviceTest("the swing goes evenly as the eye climbs") {
    for (elevation <- ArraySeq(60.0, 5.0, 0.0)) {
      val climbing = ArraySeq.tabulate(300)(i => swings(height = 100.0 * i, ArraySeq(elevation)).head)
      for ((a, b) <- climbing.zip(climbing.drop(1))) assert(b <= a + 1e-4 && a - b < 0.01, s"$elevation degrees: $a, $b")
    }
  }

  deviceTest("the light in the mean stays, and swings by what was asked; an eye that sees 0.1 s at once keeps 42 % of that") {
    val step = 1.0 / 240
    val kept = 24
    // of an even width of 0.1 s
    val weights = ArraySeq.tabulate(4 * kept + 1)(i => Math.exp(-Math.PI * Math.pow((i - 2 * kept) * step / 0.1, 2)))
    for ((swing, forEye) <- ArraySeq((0.117, 0.045), (0.228, 0.092), (0.361, 0.156))) {
      val seen = lights(swing, 0 until 40, ArraySeq.tabulate(256 * 24)(_ / 24.0)).map(_.map(_.g))
      assert(mean(seen.flatten) === 1.0 +- 0.005)
      assert(deviation(seen.flatten) === swing +- 0.07 * swing)
      val inRow = lights(swing, 0 until 40, ArraySeq.tabulate(240 * 20)(_ * step)).map(_.map(_.g))
      val averaged = inRow.flatMap(star => star.sliding(weights.size).map(part => part.lazyZip(weights).map(_ * _).sum / weights.sum))
      assert(deviation(averaged) === forEye +- 0.13 * forEye, s"$swing")
    }
  }

  deviceTest("the light goes as fast as a display of 60 frames can show, and is as fine after days") {
    val swing = 0.36
    for (from <- ArraySeq(0.0, 500_000.0)) {
      val seen = lights(swing, 0 until 6, ArraySeq.tabulate(2048)(i => from + i / 128.0)).map(_.map(star => Math.log(star.g)))
      for (star <- seen) {
        val whole = powerOver(star, 0)
        assert(powerOver(star, 30) < 0.01 * whole && powerOver(star, 5) > 0.5 * whole)
      }
    }
  }

  deviceTest("each star twinkles by itself, and its colours part low over the horizon") {
    val moments = ArraySeq.tabulate(4096)(_ / 16.0)
    val stars = lights(swing = 0.3, 0 until 30, moments)
    for ((a, b) <- stars.zip(stars.drop(1))) assert(Math.abs(correlation(a.map(_.g), b.map(_.g))) < 0.15)

    def ofColours(elevation: Double): Double = {
      val bent = AirBend(Planet.earth, height = 0).bend(Math.toRadians(elevation))
      mean(lights(swing = 0.3, 0 until 30, moments, parted = bent).map(star => correlation(star.map(_.r), star.map(_.b))))
    }

    val (high, middle, low) = (ofColours(80), ofColours(45), ofColours(15))
    assert(high > 0.95 && middle > 0.4 && middle < 0.8 && Math.abs(low) < 0.25, s"$high, $middle, $low")
  }
}


object StarTwinkleSuite {
  private type Light = (r: Double, g: Double, b: Double)

  private final case class TwinkleWay(air: AirBend, sine: Float, pad: Pad[12] = Pad()) derives GpuStruct

  private final case class TwinkleMoment(swing: Float, parted: Float, star: Int, time: UInt) derives GpuStruct

  private def mean(of: ArraySeq[Double]): Double = of.sum / of.size

  private def deviation(of: ArraySeq[Double]): Double = {
    val middle = mean(of)
    Math.sqrt(mean(of.map(x => (x - middle) * (x - middle))))
  }

  private def correlation(a: ArraySeq[Double], b: ArraySeq[Double]): Double = {
    val (meanA, meanB) = (mean(a), mean(b))
    mean(a.lazyZip(b).map((x, y) => (x - meanA) * (y - meanB))) / (deviation(a) * deviation(b))
  }

  /** of what goes faster than so many Hz, at 128 values a second */
  private def powerOver(values: ArraySeq[Double], hertz: Int): Double = {
    val middle = mean(values)
    val step = 128.0 / values.size
    (for (i <- 1 until values.size / 2 if i * step > hertz) yield {
      var (sine, cosine) = (0.0, 0.0)
      for (k <- values.indices) {
        val window = 1 - Math.cos(2 * Math.PI * k / values.size)
        val phase = 2 * Math.PI * i * step * k / 128
        sine += (values(k) - middle) * window * Math.sin(phase)
        cosine += (values(k) - middle) * window * Math.cos(phase)
      }
      sine * sine + cosine * cosine
    }).sum
  }
}
