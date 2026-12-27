package me.kright.prostor.engine.layout

import me.kright.gametools.mathutil.{FastRange, SrgbCurve}
import me.kright.prostor.model.*

import java.lang.foreign.{Arena, MemorySegment}
import java.lang.foreign.ValueLayout.JAVA_BYTE
import scala.collection.immutable.ArraySeq

/** What tells metres on the shapes of a layout: a line at each metre, a fainter one at each half, and every second square darker, so that they are counted at a glance.
 * All of it is greys about 1, a factor on the colour of the shape. */
private[engine] object ShapeGrid {
  /** two metres of it, for the squares */
  private inline val side = 512
  private inline val inMetre = side / 2
  /** of the light that comes back */
  private inline val dark = 0.72
  private inline val ofLine = 0.3
  private inline val ofHalf = 0.62
  /** texels to each side of a metre: a line of 23 mm, and of 8 mm */
  private inline val lineHalf = 3
  private inline val halfHalf = 1

  /** where uv are metres */
  val uv: UvTransform = UvTransform(scale = Uv(0.5, 0.5))

  def texture(using Arena): Texture = {
    var greys = Array.tabulate(side * side)(i => greyAt(i % side, i / side))
    val levels = ArraySeq.newBuilder[MemorySegment]
    var width = side
    levels += texelsOf(greys)
    while (width > 1) {
      greys = halved(greys, width)
      width /= 2
      levels += texelsOf(greys)
    }
    new Texture(new TexelImage("grid of metres", side, side, TexelFormat.Rgba8, srgb = true, levels.result(), content = "prostor grid of metres 1"), Wrap.Repeat, Wrap.Repeat, smooth = true)
  }

  private def greyAt(x: Int, y: Int): Double = {
    val square = if ((x / inMetre + y / inMetre) % 2 == 0) 1.0 else dark

    def isAt(step: Int, half: Int): Boolean = Math.min(beside(x, step), beside(y, step)) < half

    if (isAt(inMetre, lineHalf)) ofLine else if (isAt(inMetre / 2, halfHalf)) square * ofHalf else square
  }

  /** texels from the middle of one to the nearest line, less a half */
  private def beside(texel: Int, step: Int): Int = Math.min(texel % step, step - 1 - texel % step)

  private def halved(greys: Array[Double], width: Int): Array[Double] = {
    val half = width / 2
    Array.tabulate(half * half) { i =>
      val corner = 2 * (i / half) * width + 2 * (i % half)
      (greys(corner) + greys(corner + 1) + greys(corner + width) + greys(corner + width + 1)) / 4
    }
  }

  private def texelsOf(greys: Array[Double])(using Arena): MemorySegment = {
    val texels = StreamMemory.allocate(greys.length, stride = 4)
    for (i <- FastRange(greys.length)) {
      val value = Math.rint(255 * SrgbCurve.fromLinear(greys(i))).toByte
      for (channel <- FastRange(3)) texels.set(JAVA_BYTE, 4L * i + channel, value)
      texels.set(JAVA_BYTE, 4L * i + 3, 255.toByte)
    }
    texels
  }
}
