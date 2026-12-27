package me.kright.prostor.importer

import me.kright.prostor.importer.leaves.{ShownPoint, ShownTriangles}

import scala.collection.immutable.ArraySeq

/** What simpler versions have lost of the first one.
 *
 * @param border null where nobody sees through behind it */
final class LodMeasure(val first: ShownTriangles, border: BorderMeasure | Null = null) {
  /** four in each triangle, or evenly chosen ones of them, no fewer than `enoughPoints` */
  val points: ArraySeq[ShownPoint] = {
    val count = LodMeasure.placesInTriangle.size.toLong * first.triangles.size
    val step = Math.max(1, count / LodMeasure.enoughPoints)
    ArraySeq.tabulate(((count + step - 1) / step).toInt) { i =>
      val (b, c) = LodMeasure.placesInTriangle((i * step % LodMeasure.placesInTriangle.size).toInt)
      first.point((i * step / LodMeasure.placesInTriangle.size).toInt, b, c)
    }
  }

  /** metres: 99 of 100 points of the first version, and of its area, are no farther from being shown by this one, nor has its border moved farther */
  def error(version: ShownTriangles): Double = {
    val distance = SurfaceDistance(version, first.metresPerUv)
    val ofSurface = distance.percentile(points, share = 0.99)
    if (border != null) border.farthest(distance, known = ofSurface) else ofSurface
  }
}

object LodMeasure {
  inline val enoughPoints = 10_000

  /** shares of the second and the third corner: the middle, and halfway from it to each corner */
  private val placesInTriangle: ArraySeq[(Double, Double)] =
    ArraySeq((1.0 / 3, 1.0 / 3), (1.0 / 6, 1.0 / 6), (2.0 / 3, 1.0 / 6), (1.0 / 6, 2.0 / 3))
}
