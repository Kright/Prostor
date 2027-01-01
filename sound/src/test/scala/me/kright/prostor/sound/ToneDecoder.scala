package me.kright.prostor.sound

/** 440 Hz to the left and 660 to the right, in pieces of an odd size, as a decoder of a program would give them.
 *
 * @param failsAt seconds */
final class ToneDecoder(val rate: Int = 44100, val channels: Int = 2, seconds: Double = 0.5, piece: Int = 1152, failsAt: Double = Double.MaxValue) extends SoundDecoder {
  /** samples of each channel that it has given since its beginning */
  @volatile var next = 0
  private val count = (seconds * rate).toInt
  @volatile var rewinds = 0
  @volatile var closes = 0
  @volatile var readsAfterClose = 0
  /** ms, that the next piece takes */
  @volatile var sleep = 0L
  @volatile var threads: Set[String] = Set.empty

  def read(samples: Array[Float]): Int = {
    threads += Thread.currentThread.getName
    if (closes > 0) readsAfterClose += 1
    if (sleep > 0) {
      Thread.sleep(sleep)
      sleep = 0
    }
    if (next >= failsAt * rate) throw new IllegalStateException("the disc is scratched")
    val frames = Math.min(Math.min(piece, samples.length / channels), count - next)
    for (i <- 0 until frames; k <- 0 until channels) samples(i * channels + k) = (0.5 * Math.sin(2 * Math.PI * (440 + 220 * k) * (next + i) / rate)).toFloat
    next += frames
    frames
  }

  def rewind(): Unit = {
    next = 0
    rewinds += 1
  }

  override def close(): Unit = closes += 1
}
