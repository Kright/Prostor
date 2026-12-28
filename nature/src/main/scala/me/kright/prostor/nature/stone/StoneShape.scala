package me.kright.prostor.nature.stone

import scala.collection.immutable.ArraySeq

/** @param radius metres
 *  @param share  of all stones */
private[nature] final case class StoneShape(radius: Double, share: Double, seed: Int) derives CanEqual


private[nature] object StoneShape {
  /** two of the most frequent size, for they lie side by side */
  val all: ArraySeq[StoneShape] = ArraySeq(StoneShape(0.22, 0.36, seed = 1), StoneShape(0.3, 0.30, seed = 2), StoneShape(0.62, 0.22, seed = 3), StoneShape(1.25, 0.09, seed = 4), StoneShape(2.5, 0.03, seed = 5))

  private val upTo = all.map(_.share).scanLeft(0.0)(_ + _).tail.toArray

  /** @param choice 0 to 1 */
  def numberOf(choice: Double): Int = {
    var i = 0
    while (i < upTo.length - 1 && choice >= upTo(i)) i += 1
    i
  }
}
