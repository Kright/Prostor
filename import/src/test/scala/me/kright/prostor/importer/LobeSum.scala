package me.kright.prostor.importer

/** The mean of GGX lobes around many normals, summed as it is; no formula of the import is used. */
final class LobeSum(slopes: Seq[(Double, Double)], alpha: Double) {
  private val normals = slopes.map { (x, y) =>
    val length = Math.sqrt(x * x + y * y + 1)
    (-x / length, 1 / length)
  }.toArray
  private val step = 0.005
  private val angles = Array.tabulate((1.5 / step).toInt)(_ * step)
  private val mean = angles.map { angle =>
    normals.iterator.map((x, z) => LobeSum.ggx(x * Math.sin(angle) + z * Math.cos(angle), alpha)).sum / normals.length
  }

  /** α of the one lobe with the least squares of differences over the hemisphere */
  def widthOfBestLobe: Double =
    (1 to 1000).map(_ / 1000.0).minBy { width =>
      angles.indices.map { i =>
        Math.sin(angles(i)) * Math.pow(mean(i) - LobeSum.ggx(Math.cos(angles(i)), width), 2)
      }.sum
    }
}

object LobeSum {
  def ggx(cosine: Double, alpha: Double): Double = {
    val d = cosine * cosine * (alpha * alpha - 1) + 1
    if (cosine > 0) alpha * alpha / (Math.PI * d * d) else 0
  }
}
