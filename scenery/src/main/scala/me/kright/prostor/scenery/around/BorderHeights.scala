package me.kright.prostor.scenery.around

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.prostor.nature.Noise
import me.kright.prostor.region.{Region, RegionCell}

/** Heights that go on beyond the border of a rectangle: as there within a short way, then as its border is as a whole, with hills of their own.
 *
 * @param blend  metres in which the one goes over into the other
 * @param inside the heights within it, and as far beyond it as they are known
 * @param border those of its border */
final class BorderHeights(west: Double, north: Double, east: Double, south: Double, blend: Double, inside: (Double, Double) => Double, border: (Double, Double) => Double) {
  // points along the border, x, z and the height
  private val points: Array[Double] = {
    val (width, depth) = (east - west, south - north)
    val around = 2 * (width + depth)
    (0 until BorderHeights.count).toArray.flatMap { i =>
      val at = (i + 0.5) * around / BorderHeights.count
      val (x, z) =
        if (at < width) (west + at, north)
        else if (at < width + depth) (east, north + at - width)
        else if (at < 2 * width + depth) (east - (at - width - depth), south)
        else (west, south - (at - 2 * width - depth))
      Array(x, z, border(x, z))
    }
  }

  def height(x: Double, z: Double): Double = {
    val far = Math.hypot(Math.max(0, Math.max(west - x, x - east)), Math.max(0, Math.max(north - z, z - south)))
    if (far <= 0) inside(x, z) else {
      val share = smoothStep(0, blend, far)
      val hills = Math.min(110, 0.02 * far) * Noise.octaves(x / 3100, z / 3100, 5) + 5 * share * Noise.octaves(x / 420, z / 420, 3)
      inside(x, z) * (1 - share) + (mean(x, z) + hills) * share
    }
  }

  /** of the border, the nearer the more */
  private def mean(x: Double, z: Double): Double = {
    var sum, weights = 0.0
    var i = 0
    while (i < points.length) {
      val (dx, dz) = (points(i) - x, points(i + 1) - z)
      val far = dx * dx + dz * dz + BorderHeights.soft
      val weight = 1 / (far * Math.sqrt(far))
      sum += weight * points(i + 2)
      weights += weight
      i += 3
    }
    sum / weights
  }
}


object BorderHeights {
  /** around the cells of a region, whose heights are known for the size of one more */
  def of(region: Region): BorderHeights =
    new BorderHeights(region.cells.west, region.cells.north, region.cells.east, region.cells.south, blend = RegionCell.side, (x, z) => region.heights.bed(x, z), (x, z) => Math.max(region.heights.bed(x, z), region.heights.water(x, z)))

  private inline val count = 96
  /** m²: nearer than that all points weigh alike */
  private inline val soft = 400.0 * 400.0
}
