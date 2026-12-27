package me.kright.prostor.tracks

import me.kright.gametools.mathutil.{FastRange, MathUtil}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import scala.collection.immutable.ArraySeq

/** Pictures of tracks: white, with holes. They are made by numbers and have their mips, so nothing prepares them. */
object TrackPicture {
  /** A picture that repeats along the track.
   *
   * @param width   a power of two, as `height` is
   * @param opacity 0 to 1, of the place across, 0 to 1 from the left, and along, 0 to 1; along it has to go round */
  def apply(name: String, width: Int = 128, height: Int = 1024)(opacity: (across: Double, along: Double) => Double): Texture = {
    require(Integer.bitCount(width) == 1 && Integer.bitCount(height) == 1, s"the picture '$name' of $width × $height, its sides are powers of two")
    given Arena = Arena.ofAuto().nn
    val first = new Array[Float](width * height)
    for (y <- FastRange(height); x <- FastRange(width)) first(y * width + x) = Math.clamp(opacity((x + 0.5) / width, (y + 0.5) / height), 0.0, 1.0).toFloat

    val levels = ArraySeq.newBuilder[Array[Float]]
    var (level, levelWidth, levelHeight) = (first, width, height)
    levels += level
    while (levelWidth > 1 || levelHeight > 1) {
      val (toWidth, toHeight) = (Math.max(levelWidth / 2, 1), Math.max(levelHeight / 2, 1))
      level = halved(level, levelWidth, toWidth, levelHeight, toHeight)
      levelWidth = toWidth
      levelHeight = toHeight
      levels += level
    }
    val image = new TexelImage(name, width, height, TexelFormat.Rgba8, srgb = true, levels.result().map(texels), content = s"track $name $width $height ${java.util.Arrays.hashCode(first)}")
    new Texture(image, Wrap.Clamp, Wrap.Repeat, smooth = true)
  }

  /** Smooth noise, 0 to 1, that goes round.
   *
   * @param x     in cells, of which there are `width`; `y` so too */
  def noise(x: Double, y: Double, width: Int, height: Int, seed: Int): Double = {
    def at(i: Int, k: Int): Double = {
      var h = Math.floorMod(i, width) * 374761393 + Math.floorMod(k, height) * 668265263 + seed * 1274126177
      h = (h ^ (h >>> 13)) * 1274126177
      ((h ^ (h >>> 16)) & 0xffff) / 65535.0
    }

    val (i, k) = (Math.floor(x).toInt, Math.floor(y).toInt)
    val (u, v) = (MathUtil.smoothStep(x - i), MathUtil.smoothStep(y - k))
    val (low, high) = (at(i, k) + (at(i + 1, k) - at(i, k)) * u, at(i, k + 1) + (at(i + 1, k + 1) - at(i, k + 1)) * u)
    low + (high - low) * v
  }

  private[tracks] lazy val rubber: Texture = TrackPicture("rubber") { (across, along) =>
    // from the middle, 0 to 1
    val aside = Math.abs(2 * across - 1)
    val edge = 1 - MathUtil.smoothStep(0.86, 1, aside + 0.1 * noise(across * 4, along * 64, 4, 64, seed = 1) - 0.05)
    val grooves = ArraySeq(0.23, 0.41, 0.59, 0.77).map(at => 1 - MathUtil.smoothStep(0.012, 0.03, Math.abs(across - at))).max
    val shoulders = 0.85 + 0.15 * MathUtil.smoothStep(0.4, 0.8, aside)
    val streaks = 0.7 + 0.3 * MathUtil.smoothStep(0.2, 0.75, 0.6 * noise(across * 40, along * 12, 40, 12, seed = 2) + 0.4 * noise(across * 90, along * 40, 90, 40, seed = 3))
    val grain = MathUtil.smoothStep(0.18, 0.5, 0.5 * noise(across * 50, along * 1000, 50, 1000, seed = 4) + 0.5 * noise(across * 25, along * 500, 25, 500, seed = 5))
    edge * shoulders * streaks * (1 - 0.7 * grooves) * (0.6 + 0.4 * grain)
  }

  private[tracks] lazy val dust: Texture = TrackPicture("dust") { (across, along) =>
    val clouds = 0.5 * noise(across * 6, along * 90, 6, 90, seed = 6) + 0.3 * noise(across * 14, along * 260, 14, 260, seed = 7) + 0.2 * noise(across * 64, along * 1024, 64, 1024, seed = 8)
    MathUtil.smoothStep(0.1, 0.75, clouds * (1 - MathUtil.smoothStep(0.45, 1, Math.abs(2 * across - 1))) * 1.3)
  }

  private[tracks] lazy val wet: Texture = TrackPicture("wet") { (across, along) =>
    val spread = Math.abs(2 * across - 1) + 0.18 * noise(across * 3, along * 14, 3, 14, seed = 9) + 0.06 * noise(across * 3, along * 37, 3, 37, seed = 11)
    (1 - MathUtil.smoothStep(0.75, 1, spread)) * (0.75 + 0.25 * noise(across * 20, along * 400, 20, 400, seed = 10))
  }

  private def halved(from: Array[Float], fromWidth: Int, width: Int, fromHeight: Int, height: Int): Array[Float] = Array.tabulate(width * height) { i =>
    val (x, y) = (i % width * (fromWidth / width), i / width * (fromHeight / height))
    val (right, below) = (fromWidth / width - 1, (fromHeight / height - 1) * fromWidth)
    val at = y * fromWidth + x
    (from(at) + from(at + right) + from(at + below) + from(at + below + right)) / 4
  }

  private def texels(opacities: Array[Float])(using Arena): java.lang.foreign.MemorySegment = {
    val memory = StreamMemory.allocate(opacities.length, stride = 4)
    memory.fill(-1)
    for (i <- FastRange(opacities.length)) memory.set(JAVA_BYTE, 4L * i + 3, Math.round(opacities(i) * 255).toByte)
    memory
  }
}
