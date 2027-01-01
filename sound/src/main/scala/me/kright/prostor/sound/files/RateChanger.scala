package me.kright.prostor.sound.files

import me.kright.prostor.sound.{SoundBlock, SoundDecoder}

/** A sound as two channels of 48 kHz, whatever it has: a windowed sinc of 32 samples, more where a higher rate comes down. Some milliseconds to make. */
private[sound] final class RateChanger(sound: SoundDecoder) {
  /** after its end it goes on from the beginning, and the two are joined as if they were one sound */
  var isLooped = false
  /** of what is looped, once it has been rewound: how many samples of 48 kHz, not a whole number, lie between its beginning and its end */
  var round = 0.0
  private var decoded = 0L

  private val channels = sound.channels
  private val step = sound.rate.toDouble / SoundBlock.rate
  private val isSame = sound.rate == SoundBlock.rate
  private val half = if (isSame) 0 else Math.ceil(16 * Math.max(1.0, step)).toInt
  private val taps = 2 * half
  private val kernels = if (isSame) Array.emptyFloatArray else RateChanger.kernels(half, cutoff = 0.95 * Math.min(1.0, 1 / step))

  private val piece = new Array[Float](2048 * channels)
  private val left = new Array[Float](piece.length / channels + taps)
  private val right = new Array[Float](left.length)
  /** silence before the first sample, so that the first one out is the first one in */
  private var count = if (isSame) 0 else half - 1
  /** in samples of `left` */
  private var at = 0.0
  /** given after the end, for the last samples to be reached */
  private var tail = half

  /** @param offset in both arrays
   * @return how many were written; fewer than `frames` only at the end */
  def read(outLeft: Array[Float], outRight: Array[Float], offset: Int, frames: Int): Int = {
    var done = 0
    while (done < frames) {
      if (at.toInt + Math.max(taps, 1) > count && !more()) return done
      if (isSame) {
        val here = Math.min(frames - done, count - at.toInt)
        System.arraycopy(left, at.toInt, outLeft, offset + done, here)
        System.arraycopy(right, at.toInt, outRight, offset + done, here)
        at += here
        done += here
      } else {
        val whole = at.toInt
        val phase = (at - whole) * RateChanger.phases
        outLeft(offset + done) = around(left, whole, phase)
        outRight(offset + done) = around(right, whole, phase)
        at += step
        done += 1
      }
    }
    done
  }

  /** drops what has been read and appends a piece; false at the end */
  private def more(): Boolean = {
    val kept = Math.max(0, count - at.toInt)
    if (kept > 0) {
      System.arraycopy(left, count - kept, left, 0, kept)
      System.arraycopy(right, count - kept, right, 0, kept)
    }
    // a step longer than what is kept goes on into the next piece
    at -= count - kept
    count = kept

    var frames = decode()
    if (frames == 0 && isLooped) {
      if (round == 0) round = decoded / step
      sound.rewind()
      frames = decode()
    }
    if (frames == 0) {
      if (tail == 0) return false
      java.util.Arrays.fill(left, count, count + tail, 0f)
      java.util.Arrays.fill(right, count, count + tail, 0f)
      count += tail
      tail = 0
      return true
    }
    var i = 0
    while (i < frames) {
      left(count + i) = orSilence(piece(i * channels))
      right(count + i) = orSilence(piece(i * channels + channels - 1))
      i += 1
    }
    count += frames
    true
  }

  private def decode(): Int = {
    val frames = sound.read(piece)
    if (frames < 0 || frames > piece.length / channels) throw new IllegalStateException(s"it says that it has read $frames samples of each channel, where there is room for ${piece.length / channels}")
    decoded += frames
    frames
  }

  private def orSilence(sample: Float): Float = if (sample.isFinite) sample else 0

  private def around(samples: Array[Float], first: Int, phase: Double): Float = {
    val row = phase.toInt
    val share = (phase - row).toFloat
    val kernel = row * taps
    var sum = 0f
    var i = 0
    while (i < taps) {
      val near = kernels(kernel + i)
      sum += samples(first + i) * (near + share * (kernels(kernel + taps + i) - near))
      i += 1
    }
    sum
  }
}


private[sound] object RateChanger {
  private inline val phases = 512

  /** a row of `2 * half` for each phase, and one for the end of the last; the sum of each is 1, or a steady sound would hum
   *
   * @param cutoff a share of half the rate of what comes in */
  private def kernels(half: Int, cutoff: Double): Array[Float] = {
    val taps = 2 * half
    val all = new Array[Float]((phases + 1) * taps)
    for (row <- 0 to phases) {
      val exact = Array.tabulate(taps)(i => Sinc.windowed(i - (half - 1) - row.toDouble / phases, half, cutoff, beta = 9))
      val sum = exact.sum
      for (i <- 0 until taps) all(row * taps + i) = (exact(i) / sum).toFloat
    }
    all
  }
}
