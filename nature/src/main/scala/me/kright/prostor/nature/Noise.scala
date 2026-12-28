package me.kright.prostor.nature

import me.kright.gametools.mathutil.MathUtil
import me.kright.prostor.model.{RawImage, Texture, Wrap}

import java.lang.foreign.{Arena, ValueLayout}

/** Smooth noise of -1 to 1, the same for the same numbers; it makes no garbage. */
object Noise {
  /** @param period cells after which it repeats, 0 for never */
  def value(x: Double, z: Double, period: Int = 0): Double = {
    val x0 = Math.floor(x).toInt
    val z0 = Math.floor(z).toInt
    val u = MathUtil.smoothStep(x - x0)
    val v = MathUtil.smoothStep(z - z0)
    if (period == 0) mix(mix(hash(x0, z0), hash(x0 + 1, z0), u), mix(hash(x0, z0 + 1), hash(x0 + 1, z0 + 1), u), v)
    else {
      val left = Math.floorMod(x0, period)
      val right = Math.floorMod(x0 + 1, period)
      val near = Math.floorMod(z0, period)
      val far = Math.floorMod(z0 + 1, period)
      mix(mix(hash(left, near), hash(right, near), u), mix(hash(left, far), hash(right, far), u), v)
    }
  }

  /** hills with smaller ones on them */
  def octaves(x: Double, z: Double, count: Int, period: Int = 0): Double = {
    var sum = 0.0
    var i = 0
    while (i < count) {
      sum += value(x * (1 << i) + 17 * i, z * (1 << i) - 31 * i, period << i) / (1 << i)
      i += 1
    }
    sum / (2 - 2.0 / (1 << count))
  }

  /** sharp crests, 0 to 1
   *
   * @param count 16 at most */
  def ridges(x: Double, z: Double, count: Int): Double = {
    var sum = 0.0
    var weights = 0.0
    var i = 0
    while (i < count) {
      val scale = ridgeScales(i)
      val crest = 1 - Math.abs(value(x * scale + 7.3 * i, z * scale + 3.1 * i))
      sum += ridgeWeights(i) * (crest * crest)
      weights += ridgeWeights(i)
      i += 1
    }
    sum / weights
  }

  def mix(a: Double, b: Double, share: Double): Double = a + (b - a) * share

  /** for shaders: in red wide spots, in green smaller ones, in blue grains; it repeats without a seam */
  def texture(using Arena): Texture = textureOf(image)

  def textureOf(noise: RawImage): Texture = new Texture(noise, Wrap.Repeat, Wrap.Repeat, smooth = true)

  def image(using Arena): RawImage = {
    val side = 512
    RawImage("noise", side, side) { (x, y) =>
      def spots(cells: Int, count: Int, contrast: Double): Int =
        Math.clamp((127.5 + 127.5 * contrast * octaves(x.toDouble * cells / side, y.toDouble * cells / side, count, period = cells)).round, 0, 255)

      0xff << 24 | spots(4, 6, contrast = 1.5) << 16 | spots(9, 6, contrast = 1.4) << 8 | spots(64, 3, contrast = 1.1)
    }
  }

  /** what a shader reads there, by the nearest texel
   *
   * @param u       1 is the whole image, which repeats
   * @param channel 0 for red */
  def sampled(image: RawImage, u: Double, v: Double, channel: Int): Double = {
    val (x, y) = (Math.floorMod(Math.floor(u * image.width).toInt, image.width), Math.floorMod(Math.floor(v * image.height).toInt, image.height))
    (image.texels.get(ValueLayout.JAVA_BYTE, 4L * (y * image.width + x) + channel) & 0xff) / 255.0
  }

  private val ridgeScales = Array.tabulate(16)(Math.pow(2.1, _))
  private val ridgeWeights = Array.tabulate(16)(Math.pow(0.45, _))

  private def hash(x: Int, z: Int): Double = {
    val h = x * 374761393 + z * 668265263
    val mixed = (h ^ (h >>> 13)) * 1274126177
    ((mixed ^ (mixed >>> 16)) & 0xffffff) / 8388607.5 - 1
  }
}
