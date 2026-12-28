package me.kright.prostor.examples.town

import scala.collection.immutable.ArraySeq

/** A hole in a wall for a window or a door, metres along it and up.
 *
 * @param rise how much higher its middle is than its sides */
final case class Opening(u: Double, toU: Double, y: Double, toY: Double, rise: Double = 0) {
  val middle: Double = (u + toU) / 2

  /** of its upper edge, from left to right */
  val top: ArraySeq[(Double, Double)] = {
    if (rise == 0) ArraySeq((u, toY), (toU, toY))
    else ArraySeq.tabulate(9) { i =>
      val aside = i / 4.0 - 1
      (middle + aside * (toU - u) / 2, toY - rise + rise * Math.sqrt(1 - aside * aside))
    }
  }

  /** its edge without the lower side, from left to right */
  val edge: ArraySeq[(Double, Double)] = (u, y) +: top :+ (toU, y)
}
