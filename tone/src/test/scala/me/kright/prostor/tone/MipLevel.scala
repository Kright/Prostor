package me.kright.prostor.tone

import scala.collection.immutable.ArraySeq

/** @param texels four numbers each, row after row */
final case class MipLevel(width: Int, height: Int, texels: Array[Double]) {
  /** this one, and each after it by the areas of the texels under it */
  def chain: ArraySeq[MipLevel] =
    ArraySeq.from(Iterator.iterate(this)(_.halved).take(32 - Integer.numberOfLeadingZeros(Math.max(width, height))))

  private def halved: MipLevel = {
    val next = MipLevel(Math.max(width / 2, 1), Math.max(height / 2, 1), new Array[Double](Math.max(width / 2, 1) * Math.max(height / 2, 1) * 4))
    for (y <- 0 until next.height; x <- 0 until next.width; (fromY, shareY) <- under(y, height, next.height); (fromX, shareX) <- under(x, width, next.width); channel <- 0 until 4) {
      next.texels((y * next.width + x) * 4 + channel) += shareX * shareY * texels((fromY * width + fromX) * 4 + channel)
    }
    next
  }

  /** which of `from` texels lie under the `i`-th of `to`, and what share of it each covers */
  private def under(i: Int, from: Int, to: Int): Seq[(Int, Double)] = {
    val first = i.toDouble * from / to
    val end = (i + 1.0) * from / to
    (first.toInt until Math.min(from, Math.ceil(end - 1e-9).toInt)).map(k => (k, (Math.min(end, k + 1) - Math.max(first, k)) * to / from))
  }
}
