package me.kright.prostor.sound

import java.util.SplittableRandom
import scala.collection.immutable.ArraySeq

/** For a [[SoundVoice]]: pushes that come round and round, as cylinders fire, blades go by, stones lie under a wheel. A push rises to its strength and falls to 0; what is heard of a flow is its change from sample to sample.
 *
 * All may change while it sounds: a push keeps to its end what it began with.
 * Pushes that are not alike, or not evenly far apart, give the growl under the tone, for then only the whole round repeats.
 *
 * @param places    of the pushes in a round, 0 to 1
 * @param strengths one for each
 * @param seed      of what is uneven */
final class PulseTrain(places: ArraySeq[Double], strengths: ArraySeq[Double], seed: Long) {
  require(strengths.nonEmpty && strengths.size == places.size && places.forall(place => place >= 0 && place < 1), s"a push at least, each with a place from 0 to 1 and a strength, not $places and $strengths")
  /** what a push lasts, a share of a round, up to 0.8 */
  var width: Double = 0.5 / strengths.size
  /** what of it is the rise: the shorter the sharper */
  var rise: Double = 0.2
  /** By how much a push is another than the last one of its place: stronger or weaker by this share at most, and later by up to half of it, of the mean way between two. An engine that pulls has 0.05, one that idles 0.2. */
  var unevenness: Double = 0.05
  /** who knows how strong each push is, in place of [[unevenness]] of its strength */
  var shares: PulseShares | Null = null

  /** by how much of a round each push comes later than its place, from its next beginning on: cylinders at the ends of pipes that are not alike, by their seconds, times the rounds a second */
  val later: Array[Double] = new Array[Double](strengths.size)

  private val random = new SplittableRandom(seed)
  private val usual = strengths.toArray
  private val now = strengths.toArray
  private val late = new Array[Double](usual.length)
  /** none has begun before the first of its round: so short a push is over */
  private val widths = Array.fill(usual.length)(Double.MinPositiveValue)
  private val rises = new Array[Double](usual.length)
  /** of the round, for each push since its own beginning */
  private val gone = places.map(1 - _).toArray
  /** of [[shares]], for each push */
  private val taken = new Array[Long](usual.length)

  /** @param rounds that have gone by since the last sample: hertz of a round / [[SoundBlock.rate]] */
  def next(rounds: Double): Double = {
    var sum = 0.0
    var i = 0
    while (i < gone.length) {
      gone(i) += rounds
      if (gone(i) >= 1) {
        gone(i) -= 1
        now(i) = usual(i) * nextShare(i)
        widths(i) = width
        rises(i) = rise
        // it has to end before it begins again
        late(i) = Math.min(later(i) + 0.5 * unevenness * random.nextDouble() / gone.length, 1 - width)
      }
      val share = (gone(i) - late(i)) / widths(i)
      if (share > 0 && share < 1) sum += now(i) * PulseTrain.shape(share, rises(i))
      i += 1
    }
    sum
  }

  /** It turns on from where another one stands, with the pushes that are under way if there are as many. */
  def goOnFrom(before: PulseTrain): Unit = {
    val angle = before.gone(0) + before.first
    val isAlike = before.gone.length == gone.length
    var i = 0
    while (i < gone.length) {
      gone(i) = angle - places(i)
      gone(i) -= Math.floor(gone(i))
      if (isAlike) {
        now(i) = if (before.usual(i) == 0) usual(i) else usual(i) * before.now(i) / before.usual(i)
        widths(i) = before.widths(i)
        rises(i) = before.rises(i)
        late(i) = before.late(i)
        taken(i) = before.taken(i)
      }
      i += 1
    }
  }

  private def first: Double = places(0)

  private def nextShare(push: Int): Double = {
    val drawn = 1 + unevenness * (2 * random.nextDouble() - 1)
    val told = shares
    if (told == null || push >= told.pushes) return drawn

    val count = told.count(push)
    if (taken(push) >= count) return drawn

    taken(push) = Math.max(taken(push), count - PulseShares.kept)
    val share = told(push, taken(push))
    taken(push) += 1
    share
  }
}


object PulseTrain {
  /** pushes at even distances */
  def even(strengths: ArraySeq[Double], seed: Long): PulseTrain = new PulseTrain(ArraySeq.tabulate(strengths.size)(_.toDouble / strengths.size), strengths, seed)

  /** without a corner at its ends and at its top */
  private def shape(share: Double, rise: Double): Double = {
    val height = if (share < rise) share / rise else (1 - share) / (1 - rise)
    height * height * (3 - 2 * height)
  }
}
