package me.kright.prostor.bench.world

import me.kright.prostor.model.{LinearColor, RawImage, StreamMemory, Texture, Wrap}

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import scala.util.Random

/** A surface of heights by noise of all sizes, which repeats without a seam; its colour goes by the height and by patches of their own. The same seed gives
 * the same texels, another seed others. */
final class PaintedImage(name: String, kind: PaintedKind, side: Int, seed: Long, low: LinearColor, high: LinearColor) {
  private val random = new Random(seed)
  private val patches = noise(from = 2, octaves = 3)
  private val heights = shaped(noise(from = if (kind == PaintedKind.Rock) 3 else 6, octaves = 7))

  /** sRGB, for the colours given are of an artist and not of a table */
  def color(using Arena): Texture = texture("color") { (x, y, texel) =>
    val height = heights(y * side + x)
    val patch = 0.75f + 0.5f * patches(y * side + x)

    def of(low: Double, high: Double): Byte = Math.clamp(Math.round(255 * patch * (low + (high - low) * height)), 0L, 255L).toByte

    texel(0) = of(low.r, high.r)
    texel(1) = of(low.g, high.g)
    texel(2) = of(low.b, high.b)
  }

  /** @param steepness of the slopes */
  def normals(steepness: Double)(using Arena): Texture = texture("normal") { (x, y, texel) =>
    val scale = steepness * side / 64
    val across = scale * (heights(y * side + (x + side - 1) % side) - heights(y * side + (x + 1) % side))
    val up = scale * (heights((y + 1) % side * side + x) - heights((y + side - 1) % side * side + x))
    val length = Math.sqrt(across * across + up * up + 1)

    def of(value: Double): Byte = Math.round(127.5 + 127.5 * value / length).toByte

    texel(0) = of(across)
    texel(1) = of(up)
    texel(2) = of(1)
  }

  private def texture(what: String)(paint: (Int, Int, Array[Byte]) => Unit)(using Arena): Texture = {
    val texels = StreamMemory.allocate(side * side, stride = 4)
    val texel = new Array[Byte](4)
    texel(3) = -1
    for (y <- 0 until side) {
      var x = 0
      while (x < side) {
        paint(x, y, texel)
        val offset = (y.toLong * side + x) * 4
        for (channel <- 0 until 4) texels.set(JAVA_BYTE, offset + channel, texel(channel))
        x += 1
      }
    }
    new Texture(new RawImage(s"$name $what", side, side, texels), Wrap.Repeat, Wrap.Repeat, smooth = true)
  }

  private def shaped(noise: Array[Float]): Array[Float] = {
    if (kind == PaintedKind.Bricks || kind == PaintedKind.Rock) for (y <- 0 until side) {
      var x = 0
      while (x < side) {
        val i = y * side + x
        noise(i) = if (kind == PaintedKind.Rock) 1 - Math.abs(2 * noise(i) - 1) else {
          // 8 by 32 of them
          val row = y * 32 / side
          val along = (x * 8.0 / side + 0.5 * (row & 1)) % 1.0
          val up = (y * 32.0 / side) % 1.0
          val isJoint = along < 0.04 || up < 0.14
          if (isJoint) 0.1f * noise(i) else 0.45f + 0.55f * noise(i)
        }
        x += 1
      }
    }
    noise
  }

  /** from 0 to 1 */
  private def noise(from: Int, octaves: Int): Array[Float] = {
    val sum = new Array[Float](side * side)
    var weight = 0.5f
    for (octave <- 0 until octaves) {
      val cells = Math.min(from << octave, side)
      val lattice = Array.fill(cells * cells)(random.nextFloat())
      for (y <- 0 until side) {
        val v = y.toFloat * cells / side
        val row = v.toInt
        val (above, below) = (row * cells, (row + 1) % cells * cells)
        val t = eased(v - row)
        var x = 0
        while (x < side) {
          val u = x.toFloat * cells / side
          val column = u.toInt
          val next = if (column + 1 == cells) 0 else column + 1
          val s = eased(u - column)
          val top = lattice(above + column) + s * (lattice(above + next) - lattice(above + column))
          val bottom = lattice(below + column) + s * (lattice(below + next) - lattice(below + column))
          sum(y * side + x) += weight * (top + t * (bottom - top))
          x += 1
        }
      }
      weight /= 2
    }
    sum
  }

  private def eased(t: Float): Float = t * t * (3 - 2 * t)
}
