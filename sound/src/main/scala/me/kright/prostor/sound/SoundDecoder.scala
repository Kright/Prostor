package me.kright.prostor.sound

/** Samples that come piece by piece, for a [[SoundStream]]: a format that is not read here, or a sound that is made as it goes. One thread at a time calls it, but not always the same one. */
trait SoundDecoder extends AutoCloseable {
  /** samples a second of each channel, 4000 to 384 000, always the same */
  def rate: Int

  /** 1, or 2 for left and right, always the same */
  def channels: Int

  /** The next ones, the loudest from -1 to 1. It may give fewer than there is room for.
   *
   * @param samples left, right, left, right, … from its beginning; one beside another if there is one channel
   * @return how many of each channel; 0 at the end */
  def read(samples: Array[Float]): Int

  /** to the first sample, for a loop */
  def rewind(): Unit

  /** once, after the last call of the others: the sound has ended, was stopped or has failed */
  def close(): Unit = ()
}
