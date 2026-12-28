package me.kright.prostor.sound.mixing

/** Nothing leaves it above [[Limiter.ceiling]]: it sees 3 ms ahead and is quieter before a peak comes. What stays below comes out as it is, to the bit. */
private[sound] final class Limiter {
  import Limiter.*

  private val left = new Array[Float](ahead)
  private val right = new Array[Float](ahead)
  /** whole numbers of [[one]], so that their sum stays exact for ever */
  private val gains = Array.fill(ahead)(one)
  private var sum = one * ahead
  private var released = one
  private var at = 0
  /** those of the last samples that no later one goes below, and when they were: a ring */
  private val leastGains = new Array[Long](ahead)
  private val leastTimes = new Array[Long](ahead)
  private var first, count = 0
  private var time = 0L

  /** the strongest it has done of late, 1 for nothing */
  @volatile var gain = 1f

  def process(outLeft: Array[Float], outRight: Array[Float]): Unit = {
    var strongest = one
    var i = 0
    while (i < outLeft.length) {
      val l = outLeft(i)
      val r = outRight(i)
      follow(Math.max(Math.abs(l), Math.abs(r)))
      val next = if (at + 1 == ahead) 0 else at + 1
      if (sum == one * ahead) {
        outLeft(i) = delayed(left, next, l)
        outRight(i) = delayed(right, next, r)
      } else {
        val now = sum / ahead
        strongest = Math.min(strongest, now)
        val factor = (now * (1.0 / one)).toFloat
        outLeft(i) = within(delayed(left, next, l) * factor)
        outRight(i) = within(delayed(right, next, r) * factor)
      }
      at = next
      i += 1
    }
    gain = Math.min((strongest * (1.0 / one)).toFloat, gain + (1 - gain) * 0.01f)
  }

  /** the one of `ahead - 1` samples ago */
  private def delayed(samples: Array[Float], next: Int, now: Float): Float = {
    samples(at) = now
    samples(next)
  }

  private def within(sample: Float): Float = Math.max(-ceiling, Math.min(ceiling, sample))

  private def follow(peak: Float): Unit = {
    time += 1
    val needed = if (peak <= ceiling) one else (ceiling.toDouble / peak * one).toLong
    if (count > 0 && leastTimes(first) <= time - ahead) {
      first = if (first + 1 == ahead) 0 else first + 1
      count -= 1
    }
    if (needed < one) {
      while (count > 0 && leastGains((first + count - 1) % ahead) >= needed) count -= 1
      leastGains((first + count) % ahead) = needed
      leastTimes((first + count) % ahead) = time
      count += 1
    }
    val least = if (count > 0) leastGains(first) else one
    released = Math.min(least, released + ((one - released) >> release) + 1)
    if (released > one) released = one
    sum += released - gains(at)
    gains(at) = released
  }
}


private[sound] object Limiter {
  /** 1 dB below the end: between two samples a card goes higher than both */
  inline val ceiling = 0.8912509f
  /** samples, 3 ms */
  private inline val ahead = 144
  private inline val one = 1L << 30
  /** a third is left after 2^release samples, 85 ms */
  private inline val release = 12
}
