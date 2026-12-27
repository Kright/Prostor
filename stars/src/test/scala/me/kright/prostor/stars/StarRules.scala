package me.kright.prostor.stars

import me.kright.gametools.pga3d.Pga3dVector

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Makes the list of the sky out of the entries of the catalogue. What the rules are for is in the README. */
final class StarRules(entries: ArraySeq[DraperEntry]) {
  import StarRules.*

  /** the brightest first */
  val stars: ArraySeq[SnapshotStar] = {
    val found = mutable.ArrayBuffer[SnapshotStar]()
    // two numbers, one place and one magnitude: it is the light of both
    val all = entries.filter(isStar).sortBy(_.number)
    val ofBoth = all.zip(all.drop(1)).filter((one, next) => one.towards == next.towards && one.visual == next.visual).map(_._2.number).toSet
    for (entry <- all if !ofBoth(entry.number); magnitude <- magnitudeOf(entry)) {
      found += SnapshotStar(entry.number, entry.towards, magnitude, ColourOfClass.of(entry))
    }
    ArraySeq.from(found).groupBy(_.towards).values.filter(double => together(double.map(_.magnitude)) <= limit).flatten
      .map(moved).to(ArraySeq).sortBy(star => (star.magnitude, star.number))
  }
}


object StarRules {
  /** what an eye sees, 6.5 in the band V, on the scale of the catalogue */
  private val limit = 6.605
  /** from the time of the places in the catalogue to J2000 */
  private val years = 100

  /** NASA's table has 0.9 for the first, 5.6 for the second, and there is no such star in the sky. */
  private val misprints = Set(78916, 62122)

  private def isStar(entry: DraperEntry): Boolean = !entry.spectralClass.startsWith("P") && !entry.spectralClass.startsWith("C") && !misprints(entry.number)

  private def magnitudeOf(entry: DraperEntry): Option[Double] = {
    OldBooks.ranges.get(entry.number).map(_.usual)
      .orElse(OldBooks.magnitudes.get(entry.number))
      .orElse(Option.when(!entry.isVariable)(entry.visual).flatten)
  }

  private def moved(star: SnapshotStar): SnapshotStar = {
    OldBooks.motions.get(star.number) match {
      case None => star
      case Some(motion) =>
        val east = Pga3dVector(-star.towards.y, star.towards.x, 0)
        val north = Pga3dVector.crossRightHanded(star.towards, east.normalizedByNorm)
        // `east` is as short as the circle of the declination
        val way = east * Math.toRadians(motion.rightAscension * 15 / 3600) + north * Math.toRadians(motion.declination / 3600)
        star.copy(towards = (star.towards + way * years).normalizedByNorm)
    }
  }

  private def together(magnitudes: ArraySeq[Double]): Double = -2.5 * Math.log10(magnitudes.map(m => Math.pow(10, -0.4 * m)).sum)
}
