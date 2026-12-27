package me.kright.prostor.bench

import scala.collection.immutable.ArraySeq

/** What pairs of turns say of a change, without a guess how noise is spread.
 *
 * @param before ns, the median
 * @param after  the same
 * @param share  0.1 if it takes a tenth more
 * @param low    the bounds of the share, wrong once in 160 for 12 pairs
 * @param high   the other */
final case class TimeChange(before: Double, after: Double, share: Double, low: Double, high: Double) derives CanEqual {
  /** by how much the share is uncertain */
  def blur: Double = (high - low) / 2

  /** not by noise, and enough to care */
  def isSeen(over: ArraySeq[TimeLimit]): Boolean =
    (low > 0 || high < 0) && over.exists(limit => Math.abs(share) >= limit.share && Math.abs(after - before) >= limit.ns)

  def isLike(another: TimeChange): Boolean = share.sign == another.share.sign
}


object TimeChange {
  /** @param before ns of turns
   * @param after  of those beside them */
  def of(before: ArraySeq[Double], after: ArraySeq[Double]): TimeChange = {
    require(before.size == after.size && before.size >= 4, s"${before.size} turns and ${after.size}")

    val shares = before.zip(after).map((was, is) => if (was > 0) is / was - 1 else 0).sorted
    TimeChange(median(before), median(after), median(shares), low = shares(1), high = shares(shares.size - 2))
  }

  def median(values: ArraySeq[Double]): Double = {
    val sorted = values.sorted
    (sorted((sorted.size - 1) / 2) + sorted(sorted.size / 2)) / 2
  }
}
