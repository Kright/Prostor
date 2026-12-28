package me.kright.prostor.nature

import me.kright.gametools.mathutil.MathUtil.smoothStep

/** Lands by numbers, for a [[Land]]: heights in metres at x and z. */
object Lands {
  /** An island around zero: beaches, a rolling middle, mountains between it and the shore, a bed of the sea below 0.
   *
   * @param half metres from the middle to the farthest shore
   * @param high of the mountains, metres */
  def island(half: Double, high: Double, seed: Int): (Double, Double) => Double = {
    val (byX, byZ) = shiftOf(seed)
    (x, z) => {
      val atX = x + byX
      val atZ = z + byZ
      val fromMiddle = Math.hypot(x, z)
      val inside = 1 - (fromMiddle + 0.14 * half * Noise.octaves(atX / (0.34 * half), atZ / (0.34 * half), 3)) / (0.86 * half)
      if (inside <= -0.02) Math.max(-40, 0.18 * half * (inside + 0.02) - 7.2) + tufts(atX, atZ)
      else {
        val rim = smoothStep(0.2 * half, 0.46 * half, fromMiddle + 0.06 * half * Noise.value(atX / (0.12 * half), atZ / (0.12 * half)))
        val inland = rolling(atX, atZ, 0.095 * high) + (if (rim > 0) rim * mountains(atX, atZ, 0.86 * high) else 0)
        // a beach of some tens of metres, then the land
        -6 + (inland + 6) * smoothStep(0, 0.22, inside) + 60 * Math.min(inside, 0.05) + tufts(atX, atZ)
      }
    }
  }

  /** Hills without an end, from 0 to `high`. */
  def hills(high: Double, seed: Int): (Double, Double) => Double = {
    val (byX, byZ) = shiftOf(seed)
    val wide = 90 + 11 * high
    (x, z) => {
      val (atX, atZ) = (x + byX, z + byZ)
      (high - 0.3) * (0.5 + 0.5 * Noise.octaves(atX / wide, atZ / wide, 5)) + tufts(atX, atZ) + 0.15
    }
  }

  /** The same with a level place in it, for a town, an airfield, a start: level within `radius`, and its own again at one and a half of that. */
  def level(wild: (Double, Double) => Double, x: Double, z: Double, radius: Double, height: Double): (Double, Double) => Double = (atX, atZ) => {
    val far = Math.hypot(atX - x, atZ - z)
    if (far <= radius) height else Noise.mix(height, wild(atX, atZ), smoothStep(radius, 1.5 * radius, far))
  }

  /** woods, and clearings with a tree here and there, for the `cover` of a [[Land]] */
  def groves(seed: Int): (Double, Double) => Double = {
    val (byX, byZ) = shiftOf(seed)
    (x, z) => Math.max(smoothStep(-0.02, 0.16, Noise.octaves((x + byX) / 330, (z + byZ) / 330, 3)), 0.008)
  }

  private def rolling(x: Double, z: Double, high: Double): Double = {
    val height = high * (0.5 + 0.5 * Noise.octaves(x / 430, z / 430, 4)) + 0.1 * high * Noise.octaves(x / 95, z / 95, 3)
    Math.max(height, 2.5)
  }

  /** crests bent by noise, with gullies down their sides */
  private def mountains(x: Double, z: Double, high: Double): Double = {
    val bentX = x + 120 * Noise.octaves(x / 420, z / 420, 3)
    val bentZ = z + 120 * Noise.octaves(x / 420 + 7, z / 420, 3)
    val wide = 300 + 1.5 * high
    val crests = Noise.ridges(bentX / wide, bentZ / wide, 7)
    val gullies = Noise.ridges(bentX / 170 + 3, bentZ / 170, 4)
    high * (0.05 + 0.85 * Math.pow(crests, 1.6) + 0.1 * gullies * smoothStep(0.15, 0.6, crests))
  }

  /** what a foot feels */
  private def tufts(x: Double, z: Double): Double = 0.1 * Noise.octaves(x / 4.1, z / 4.1, 2)

  /** noise is 0 at whole numbers of all sizes at once near zero, and one seed is to be another land */
  private def shiftOf(seed: Int): (Double, Double) = (1013.7 + 7919.3 * Math.floorMod(seed, 97), 2027.3 + 6101.9 * Math.floorMod(seed * 31, 89))
}
