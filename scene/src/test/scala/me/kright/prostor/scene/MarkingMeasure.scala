package me.kright.prostor.scene

import me.kright.prostor.view.HdrTestPixels

/** What is seen of the markings of a [[MarkedGround]] against the same meshes without the ground, by the distance: so an edge or a line thinner than a pixel is no difference. */
final class MarkingMeasure {
  import MarkingMeasure.*

  private val whole = new Array[Double](rings.length)
  private val lost = new Array[Double](rings.length)
  private val changed = new Array[Double](rings.length)
  private var hiddenBefore: Array[Double] | Null = null
  /** of markings behind hills */
  private var (behindHills, throughHills) = (0.0, 0.0)
  /** pixels of things that stand before markings */
  private var (beforeMarkings, throughThings) = (0L, 0L)

  /** a frame, the next one of a movement
   *
   * @param ground without markings
   * @param alone  the markings and the things without the ground */
  def add(ground: HdrTestPixels, alone: HdrTestPixels, seen: HdrTestPixels): Unit = {
    val hidden = new Array[Double](ground.width * ground.height)
    val before = hiddenBefore
    for (y <- 0 until ground.height; x <- 0 until ground.width) {
      val surface = ground.nits(x, y)
      val marking = alone.nits(x, y)
      val share = marking.r / 1000
      val shown = Math.min(seen.nits(x, y).r / 1000, 1)
      if (surface.b > 999) {
        beforeMarkings += 1
        if (shown > 0.1) throughThings += 1
      } else if (share > 0.1 && marking.b < 1 && surface.b < 1 && surface.g > 0) {
        val distance = marking.g / share
        val farther = distance / surface.g
        val ring = rings.indexWhere(distance < _)
        if (farther > hiddenFrom) {
          behindHills += share
          throughHills += shown
        } else if (farther < seenTo && ring >= 0) {
          val at = y * ground.width + x
          hidden(at) = Math.max(share - shown, 0)
          whole(ring) += share
          lost(ring) += hidden(at)
          if (before != null) changed(ring) += Math.abs(hidden(at) - before(at))
        }
      }
    }
    hiddenBefore = hidden
  }

  /** of markings that lie open, by [[rings]] */
  def lostShares: Seq[Double] = lost.toSeq.zip(whole).map(_ / _)

  /** what comes and goes from a frame to the next, by the same */
  def flickerShares: Seq[Double] = changed.toSeq.zip(whole).map(_ / _)

  def throughHillsShare: Double = throughHills / behindHills

  def throughThingsShare: Double = throughThings.toDouble / beforeMarkings

  override def toString: String = {
    def told(shares: Seq[Double]): String = shares.map(share => f"${100 * share}%5.1f").mkString(" ")

    f"lost ${told(lostShares)}, flickers ${told(flickerShares)}, through hills ${100 * throughHillsShare}%5.1f, through things ${100 * throughThingsShare}%5.2f"
  }
}


object MarkingMeasure {
  /** metres */
  val rings: Seq[Double] = Seq(10, 30, 100, 300, 500)
  // how much farther than the ground of its pixel a marking is that lies on it, and one behind a hill: a pixel is many metres long far away
  private val seenTo = 1.15
  private val hiddenFrom = 1.5
}
