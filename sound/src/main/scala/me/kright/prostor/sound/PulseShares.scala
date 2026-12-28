package me.kright.prostor.sound

import java.util.concurrent.atomic.AtomicLongArray

/** How strong the pushes of a [[PulseTrain]] are, one by one, from who computes them: a physics that knows each firing of an engine. It is told on the loop and read on the thread of the mixer.
 * Each push of the train takes the next share of its place; when none is there it draws one of its own, and of more than [[PulseShares.kept]] that wait the oldest are passed over. */
final class PulseShares(val pushes: Int) {
  private val shares = new Array[Double](pushes * PulseShares.kept)
  private val counts = new AtomicLongArray(pushes)

  /** @param push  its place in the train, from 0
   * @param share of its usual strength: 1 for an ordinary one, 0 for a misfire; what is no such number counts as 0 */
  def tell(push: Int, share: Double): Unit = {
    val count = counts.get(push)
    shares(push * PulseShares.kept + (count % PulseShares.kept).toInt) = if (share > 0) Math.min(share, 10) else 0
    counts.set(push, count + 1)
  }

  /** how many there have been of a place */
  private[sound] def count(push: Int): Long = counts.get(push)

  private[sound] def apply(push: Int, number: Long): Double = shares(push * PulseShares.kept + (number % PulseShares.kept).toInt)
}


object PulseShares {
  /** of each place: at 6000 turns in a minute 0.16 s */
  inline val kept = 8
}
