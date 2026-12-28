package me.kright.prostor.nature.ground

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.prostor.model.{RawImage, Texture, Wrap}
import me.kright.prostor.nature.{GroundPictures, Noise}

import java.lang.foreign.Arena
import scala.util.Random

/** [[GroundPictures]] by numbers. */
private[nature] object PictureMaker {
  private inline val side = 512

  def all(using Arena): GroundPictures = GroundPictures(turf, soil, rock, sand, Noise.texture)

  /** blades from above, over moss */
  private def turf(using Arena): Texture = {
    val random = new Random(1)
    val heights = tabulated((x, y) => 0.18 * noise(x, y, 16, 4))
    val tones = tabulated((x, y) => 0.22 + 0.2 * noise(x, y, 32, 3))
    for (_ <- 0 until 5200) {
      val (x, y, turn) = (random.nextDouble() * side, random.nextDouble() * side, random.nextDouble() * 2 * Math.PI)
      val long = random.between(18.0, 60.0)
      val (wide, top, tone, bend) = (random.between(1.0, 2.1), random.between(0.35, 1.0), random.between(0.4, 1.0), random.between(-0.9, 0.9))
      val steps = (long * 1.5).toInt
      for (i <- 0 to steps; t = i.toDouble / steps; w <- -2 to 2) {
        val angle = turn + bend * t
        val across = 0.6 * w
        val half = wide * (1 - 0.8 * t) + 0.3
        if (Math.abs(across) <= half) {
          val height = top * Math.sin(Math.PI * Math.min(0.15 + 0.6 * t, 1)) * (1 - 0.25 * Math.abs(across) / half)
          val at = indexOf((x + Math.cos(angle) * long * t - Math.sin(angle) * across).round.toInt, (y + Math.sin(angle) * long * t + Math.cos(angle) * across).round.toInt)
          if (height > heights(at)) {
            heights(at) = height
            tones(at) = tone * (0.55 + 0.45 * height)
          }
        }
      }
    }
    texture("turf", relief = 7, heights, tones)
  }

  /** lumps and small stones */
  private def soil(using Arena): Texture = {
    val heights = tabulated((x, y) => 0.45 * noise(x, y, 8, 7))
    val tones = tabulated((x, y) => 0.15 + 0.6 * noise(x, y, 24, 5, shift = 0.3))
    addStones(heights, tones)
    texture("soil", relief = 9, heights, tones)
  }

  /** crests broken by cracks, wide and fine, with a rough grain */
  def rock(using Arena): Texture = {
    def crack(cells: Int, wide: Double, shift: Double)(x: Int, y: Int): Double = smoothStep(0.0, wide, Math.abs(noise(x, y, cells, 4, shift) - 0.5))

    val wide = crack(cells = 6, wide = 0.07, shift = 0.4)
    val fine = crack(cells = 17, wide = 0.05, shift = 0.1)
    val heights = tabulated { (x, y) =>
      val crest = 1 - Math.abs(2 * noise(x, y, 5, 5) - 1)
      (0.3 * crest + 0.4 * noise(x, y, 11, 6)) * (0.5 + 0.35 * wide(x, y) + 0.15 * fine(x, y)) + 0.2 * noise(x, y, 64, 3) + 0.02
    }
    texture("rock", relief = 22, heights, tabulated((x, y) => 0.4 * noise(x, y, 14, 6, shift = 0.7) + 0.7 * noise(x, y, 128, 2) + 0.9 * heights(indexOf(x, y)) + 0.12 * fine(x, y)))
  }

  /** ripples here and there */
  def sand(using Arena): Texture = {
    val heights = tabulated { (x, y) =>
      val bent = y + 26 * noise(x, y, 3, 3) + 6 * noise(x, y, 12, 2)
      0.35 + 0.10 * Math.sin(2 * Math.PI * bent * 14 / side) * smoothStep(0.45, 0.75, noise(x, y, 4, 2, shift = 0.2)) + 0.25 * noise(x, y, 9, 4) + 0.12 * noise(x, y, 128, 2)
    }
    texture("sand", relief = 7, heights, tabulated((x, y) => 0.35 + 0.4 * noise(x, y, 128, 2) + 0.3 * (heights(indexOf(x, y)) - 0.35)))
  }

  private def addStones(heights: Array[Double], tones: Array[Double]): Unit = {
    val random = new Random(2)
    for (_ <- 0 until 1500) {
      val radius = 1.2 + 5.8 * Math.pow(random.nextDouble(), 3)
      val (x, y, tone, turn, flat) = (random.nextDouble() * side, random.nextDouble() * side, random.between(0.35, 1.0), random.nextDouble() * Math.PI, random.between(0.6, 1.0))
      val reach = radius.ceil.toInt
      for (dy <- -reach to reach; dx <- -reach to reach) {
        val (u, v) = ((dx * Math.cos(turn) + dy * Math.sin(turn)) / radius, (dy * Math.cos(turn) - dx * Math.sin(turn)) / (radius * flat))
        val far = Math.pow(Math.pow(Math.abs(u), 2.6) + Math.pow(Math.abs(v), 2.6), 1 / 2.6)
        val at = indexOf(x.toInt + dx, y.toInt + dy)
        val height = if (far < 1) heights(at) * 0.4 + 0.5 * Math.min(radius / 7 + 0.25, 1) * Math.sqrt(1 - far * far) + 0.15 else 0
        if (height > heights(at)) {
          heights(at) = height
          tones(at) = tone * smoothStep(1, 0.75, far) + 0.1
        }
      }
    }
  }

  /** @param relief texels that a height of 1 is */
  private def texture(name: String, relief: Double, heights: Array[Double], tones: Array[Double])(using Arena): Texture = {
    val middle = 0.5 - tones.sum / tones.length
    val image = RawImage(name, side, side) { (x, y) =>
      val leanX = (heights(indexOf(x - 1, y)) - heights(indexOf(x + 1, y))) * relief / 2
      val leanY = (heights(indexOf(x, y - 1)) - heights(indexOf(x, y + 1))) * relief / 2
      val share = 0.5 / Math.sqrt(1 + leanX * leanX + leanY * leanY)
      byte(tones(indexOf(x, y)) + middle) << 24 | byte(0.5 + leanX * share) << 16 | byte(0.5 + leanY * share) << 8 | byte(heights(indexOf(x, y)))
    }
    new Texture(image, Wrap.Repeat, Wrap.Repeat, smooth = true)
  }

  private def tabulated(of: (Int, Int) => Double): Array[Double] = Array.tabulate(side * side)(i => of(i % side, i / side))

  private def noise(x: Int, y: Int, cells: Int, count: Int, shift: Double = 0): Double =
    0.5 + 0.5 * Noise.octaves(x.toDouble * cells / side + shift * cells, y.toDouble * cells / side, count, period = cells)

  private def indexOf(x: Int, y: Int): Int = (y & (side - 1)) * side + (x & (side - 1))

  private def byte(share: Double): Int = Math.clamp((255 * share).round, 0, 255)
}
